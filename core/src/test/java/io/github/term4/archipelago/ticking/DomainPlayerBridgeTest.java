package io.github.term4.archipelago.ticking;

import io.github.term4.polyp.Polyp;
import io.github.term4.polyp.platform.player.PolypPlayer;
import io.github.term4.polyp.world.MechanicsWorld;
import io.github.term4.archipelago.shard.Shard;
import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.polyp.world.MechanicsWorld;
import net.minestom.server.MinecraftServer;
import io.github.term4.archipelago.event.ticking.DomainTickEvent;
import net.minestom.server.event.EventNode;
import net.minestom.server.event.Event;
import net.minestom.server.property.ServerProperties;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.coordinate.Vec;
import net.minestom.server.network.packet.client.play.ClientPlayerPositionPacket;
import net.minestom.server.network.packet.client.play.ClientTeleportConfirmPacket;
import net.minestom.server.network.player.GameProfile;
import net.minestom.server.network.player.PlayerConnection;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tennacle.glue.ShardBridge;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The cross-repo player seam with the REAL mechanics class: a {@code PolypPlayer} joining a domain-bound
 * shard ticks (packets and all) on the shard's clock thread; leaving hands it back to the server.
 */
class DomainPlayerBridgeTest extends HeadlessServerTest {

    @BeforeAll
    static void wire() {
        ShardBridge.install(); // the ownership gate and shard clocks; passed before only after a class that installed it
    }

    public static class CountingPlayer extends PolypPlayer {
        final AtomicLong ticks = new AtomicLong();
        final AtomicLong gated = new AtomicLong();
        volatile String thread = "";

        public CountingPlayer(PlayerConnection connection, GameProfile profile) {
            super(connection, profile);
        }

        @Override public void tick(long time) {
            if (!MechanicsWorld.ownsCurrentTick(this)) { // only EFFECTIVE ticks count, like the sk detectors
                gated.incrementAndGet();
                return;
            }
            thread = Thread.currentThread().getName();
            ticks.incrementAndGet();
            super.tick(time);
        }
    }

    @Test
    void playersTickOnTheirShardsClockAndReleaseOnLeave() {
        MinecraftServer.getConnectionManager().setPlayerProvider(CountingPlayer::new);
        ExecutionDomain domain = ExecutionDomain.create();
        try {
            CountingPlayer player = (CountingPlayer) FakePlayer.connect(instance,
                    new Pos(0.5, 70, 0.5), "DomainSteve").player;
            assertInstanceOf(PolypPlayer.class, player);

            Shard shard = new Shard(instance, domain);
            shard.join(player);
            await("the shard's clock drives the player",
                    () -> player.ticks.get() >= 3 && player.thread.startsWith("shard-domain:"));
            long before = player.ticks.get();
            await("and keeps driving it", () -> player.ticks.get() >= before + 3);

            long gated = player.gated.get();
            player.tick(System.currentTimeMillis()); // a stale driver (this thread): the polyp gate must no-op it
            assertEquals(gated + 1, player.gated.get(), "the ownership gate mirrors into polyp's covered classes");

            shard.leave(player);
            await("leave hands the player back to the server", () -> ExecutionDomain.of(player) == null);
            long released = player.ticks.get();
            LockSupport.parkNanos(200_000_000);
            assertTrue(player.ticks.get() <= released + 1, "no clock drives it anymore (headless)");
            assertNull(player.getTag(MechanicsWorld.ENTITY_TAG));
        } finally {
            // Polyp's, not Minestom's default: later tests in this JVM need the real player type
            polypPlayers();
            domain.retire();
        }
    }
    @Test
    void movesLandBeforeTheTick() {
        polypPlayers();
        ExecutionDomain domain = ExecutionDomain.create();
        EventNode<Event> node = EventNode.all("moves-first");
        try {
            PolypPlayer player = (PolypPlayer) FakePlayer.connect(instance, new Pos(0.5, 70, 0.5), "DomainMove").player;
            Shard shard = new Shard(instance, domain);
            shard.join(player);
            admitted(player, domain);
            AtomicLong armed = new AtomicLong(-1);
            AtomicReference<Double> seen = new AtomicReference<>();
            node.addListener(DomainTickEvent.class, e -> {
                if (e.domain() != domain || e.tick() != armed.get()) return;
                player.addPacketToQueue(new ClientTeleportConfirmPacket(player.getLastSentTeleportId(), player.getPosition()));
                player.addPacketToQueue(new ClientPlayerPositionPacket(new Vec(0.5, 70.42, 0.5), (byte) 0));
            });
            MinecraftServer.getGlobalEventHandler().addChild(node);
            domain.execute(() -> {
                armed.set(domain.ticks() + 1); // the move arrives between ticks
                domain.execute(() -> seen.set(player.getPosition().y())); // next tick's task
            });
            await("the next tick's task ran", () -> seen.get() != null);
            assertEquals(70.42, seen.get(), 1e-9, "the move was read before the tick's tasks");
            shard.leave(player);
        } finally {
            MinecraftServer.getGlobalEventHandler().removeChild(node);
            domain.retire();
        }
    }

    @Test
    void inputDrainsOncePerTick() {
        polypPlayers();
        ExecutionDomain domain = ExecutionDomain.create();
        EventNode<Event> node = EventNode.all("drain-once");
        try {
            PolypPlayer player = (PolypPlayer) FakePlayer.connect(instance, new Pos(0.5, 70, 0.5), "DomainCap").player;
            Shard shard = new Shard(instance, domain);
            shard.join(player);
            admitted(player, domain);
            int cap = ServerProperties.PLAYER_PACKET_PER_TICK.get();
            AtomicLong armed = new AtomicLong(-1);
            AtomicReference<Double> after = new AtomicReference<>();
            node.addListener(DomainTickEvent.class, e -> {
                if (e.domain() != domain || armed.get() < 0) return;
                if (e.tick() == armed.get()) {
                    player.addPacketToQueue(new ClientTeleportConfirmPacket(player.getLastSentTeleportId(), player.getPosition()));
                    for (int i = 1; i < cap * 2; i++) {
                        player.addPacketToQueue(new ClientPlayerPositionPacket(new Vec(0.5, 70 + i * 0.001, 0.5), (byte) 0));
                    }
                } else if (e.tick() == armed.get() + 1) {
                    after.set(player.getPosition().y()); // before this tick drains anything
                }
            });
            MinecraftServer.getGlobalEventHandler().addChild(node);
            domain.execute(() -> armed.set(domain.ticks() + 1));
            await("a tick passed", () -> after.get() != null);
            assertEquals(70 + (cap - 1) * 0.001, after.get(), 1e-9, "one tick drains one cap of packets");
            shard.leave(player);
        } finally {
            MinecraftServer.getGlobalEventHandler().removeChild(node);
            domain.retire();
        }
    }

    private static void polypPlayers() {
        MinecraftServer.getConnectionManager().setPlayerProvider(
                (conn, profile) -> Polyp.getInstance().playerFactory.apply(conn, profile));
    }

    private static void admitted(PolypPlayer player, ExecutionDomain domain) {
        await("handed to the shard", () -> ExecutionDomain.of(player) == domain);
        long alive = player.getAliveTicks();
        await("ticked by it", () -> player.getAliveTicks() >= alive + 2);
    }
}
