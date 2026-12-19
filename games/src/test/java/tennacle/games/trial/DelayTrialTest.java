package tennacle.games.trial;

import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.polyp.MechanicsKeys;
import io.github.term4.polyp.MechanicsProfile;
import io.github.term4.polyp.platform.player.PacketDelay;
import io.github.term4.polyp.presets.Preset;
import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.grotto.Game;
import io.github.term4.grotto.Outcome;
import io.github.term4.grotto.event.GameLaunchEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minestom.server.MinecraftServer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.event.EventListener;
import net.minestom.server.network.packet.server.play.SystemChatPacket;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tennacle.games.Matches;
import tennacle.games.TestWiring;
import tennacle.storage.VoteStore;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DelayTrialTest extends HeadlessServerTest {

    private static final List<VoteStore.Vote> RECORDED = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void wire() {
        TestWiring.ensure(instance);
        DelayTrial.open(new VoteStore() {
            @Override
            public CompletableFuture<Void> add(String trial, Vote vote) {
                RECORDED.add(vote);
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public CompletableFuture<List<Vote>> all(String trial) {
                return CompletableFuture.completedFuture(List.of());
            }
        });
    }

    private static String run(FakePlayer p, String command) {
        p.sent.clear();
        MinecraftServer.getCommandManager().execute(p.player, command);
        return p.sent(SystemChatPacket.class).stream()
                .map(c -> PlainTextComponentSerializer.plainText().serialize(c.message())).collect(Collectors.joining("\n"));
    }

    @Test
    void anEditClosesTheVote() throws InterruptedException {
        FakePlayer a = FakePlayer.connect(instance, new Pos(700.5, 65, 700.5), "TrialA");
        FakePlayer b = FakePlayer.connect(instance, new Pos(702.5, 65, 702.5), "TrialB");
        EventListener<GameLaunchEvent> enter = EventListener.of(GameLaunchEvent.class,
                e -> DelayTrial.enter(e.game(), DelayTrial.Arm.HIT));
        Game game = null;
        try {
            assertTrue(run(a, "delay").contains("not in a game"));
            MinecraftServer.getGlobalEventHandler().addListener(enter);
            game = Matches.start(Matches.mode("bridge"), Matches.platformFor("hypixel"),
                    List.of(List.of(a.player), List.of(b.player)));
            long deadline = System.currentTimeMillis() + 4000;
            while (Game.of(a.player) == null && System.currentTimeMillis() < deadline) {
                MinecraftServer.getSchedulerManager().processTick();
                Thread.sleep(10);
            }

            String drawn = run(a, "delay");
            assertTrue(drawn.contains("Hit hold (old), drawn for the vote"), drawn);
            assertTrue(drawn.contains("player/packetDelay): off"), drawn);
            assertTrue(drawn.contains("damage/hitHold): next_packet, up to 40 ms"), drawn);
            run(a, "vote yes");
            assertEquals(1, RECORDED.size());

            run(a, "rules damage/hitHold only()");
            run(a, "rules player/packetDelay nagle");
            String changed = run(a, "delay");
            assertTrue(changed.contains("Voting is off"), changed);
            assertTrue(changed.contains("player/packetDelay): unacknowledged, up to 40 ms"), changed);
            assertTrue(changed.contains("damage/hitHold): off"), changed);
            assertTrue(run(a, "vote yes").contains("rules were changed"));
            assertEquals(1, RECORDED.size());

            run(a, "rules player/packetDelay unset");
            run(a, "rules damage/hitHold unset");
            assertTrue(run(a, "vote yes").contains("rules were changed"), "putting it back reopens nothing");

            a.sent.clear();
            game.end(Outcome.draw());
            assertTrue(a.sent(SystemChatPacket.class).stream().noneMatch(c -> PlainTextComponentSerializer.plainText()
                    .serialize(c.message()).contains("How did the fights")));
        } finally {
            MinecraftServer.getGlobalEventHandler().removeListener(enter);
            if (game != null && game.status() == Game.Status.OPEN) game.end(Outcome.draw());
            a.player.remove();
            b.player.remove();
        }
    }

    private static MechanicsProfile on(DelayTrial.Arm arm) {
        MechanicsProfile base = Preset.HYPIXEL.profile();
        MechanicsProfile.Builder b = base.toBuilder();
        if (arm.rules != null) arm.rules.apply(b, base);
        return b.build();
    }

    private static PacketDelay stream(MechanicsProfile p) {
        return p.get(MechanicsKeys.PLAYER).packetDelay.constantOrNull();
    }

    private static PacketDelay hits(MechanicsProfile p) {
        var hold = p.get(MechanicsKeys.DAMAGE).hitHold;
        return hold == null ? null : hold.constantOrNull();
    }

    @Test
    void eachSetupLands() {
        MechanicsProfile hit = on(DelayTrial.Arm.HIT);
        assertTrue(stream(hit).holdsNothing(), "the old version holds hits alone");
        assertEquals(PacketDelay.NEXT_PACKET, hits(hit));

        MechanicsProfile stream = on(DelayTrial.Arm.STREAM);
        assertEquals(PacketDelay.NAGLE, stream(stream));
        assertNull(hits(stream));

        MechanicsProfile none = on(DelayTrial.Arm.NONE);
        assertTrue(stream(none).holdsNothing());
        assertNull(hits(none));
    }
}
