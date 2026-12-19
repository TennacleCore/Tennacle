package tennacle.games.bridge;

import io.github.term4.archipelago.shard.Shard;
import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.grotto.Game;
import io.github.term4.grotto.Outcome;
import io.github.term4.polyp.Polyp;
import net.minestom.server.MinecraftServer;
import net.minestom.server.component.DataComponents;
import net.minestom.server.coordinate.BlockVec;
import net.minestom.server.coordinate.Point;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.Player;
import net.minestom.server.entity.PlayerHand;
import net.minestom.server.event.Event;
import net.minestom.server.event.EventDispatcher;
import net.minestom.server.event.EventNode;
import net.minestom.server.event.player.PlayerTickEvent;
import net.minestom.server.instance.block.Block;
import net.minestom.server.instance.block.BlockFace;
import net.minestom.server.item.ItemStack;
import net.minestom.server.item.Material;
import net.minestom.server.item.component.EnchantmentList;
import net.minestom.server.item.enchant.Enchantment;
import net.minestom.server.network.packet.client.ClientPacket;
import net.minestom.server.network.packet.client.play.ClientPlayerActionPacket;
import net.minestom.server.network.packet.client.play.ClientPlayerBlockPlacementPacket;
import net.minestom.server.network.packet.client.play.ClientPlayerPositionPacket;
import net.minestom.server.network.packet.client.play.ClientPlayerPositionStatusPacket;
import net.minestom.server.network.packet.client.play.ClientTeleportConfirmPacket;
import net.minestom.server.network.packet.client.play.ClientUseItemPacket;
import net.minestom.server.network.packet.server.play.PlayerPositionAndLookPacket;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tennacle.games.Match;
import tennacle.games.Matches;
import tennacle.games.TestWiring;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Placements and digs replayed from the MineMen blocks captures, 2026-12-15 and 2026-12-16. */
class PlacedInPathTest extends HeadlessServerTest {

    private static final BlockVec AT = new BlockVec(-3, 65, 0);

    @BeforeAll
    static void wire() {
        TestWiring.ensure(instance);
    }

    private interface Play {
        void run(Game game, FakePlayer placer, FakePlayer runner);
    }

    private static void send(FakePlayer p, ClientPacket... packets) {
        for (ClientPacket packet : packets) p.player.addPacketToQueue(packet);
        p.player.interpretPacketQueue();
    }

    private static void stand(FakePlayer p, Pos at) {
        p.player.teleport(at).join();
        send(p, new ClientTeleportConfirmPacket(p.player.getLastSentTeleportId(), p.player.getPosition()));
        p.sent.clear();
    }

    private static ClientPacket flying() {
        return new ClientPlayerPositionStatusPacket(true, false);
    }

    private static void move(FakePlayer p, Point to, boolean ground) {
        send(p, new ClientPlayerPositionPacket(to, ground, false));
    }

    private static void ticks(Game game, int n) {
        for (int i = 0; i < n; i++) {
            long until = game.tick() + 1;
            BridgeRoundTest.tickUntil(game, "a tick", () -> game.tick() >= until);
            for (Player p : game.instance().getPlayers()) EventDispatcher.call(new PlayerTickEvent(p));
        }
    }

    private static void place(Game game, FakePlayer p) {
        p.player.setItemInMainHand(ItemStack.of(Material.WHITE_TERRACOTTA, 8));
        send(p, new ClientPlayerBlockPlacementPacket(PlayerHand.MAIN, AT.sub(0, 1, 0), BlockFace.TOP, 0.5f, 1f, 0.5f, false, false, 1), flying());
        ticks(game, 1);
    }

    private static boolean placed(Game game) {
        return game.shard().getBlock(AT).defaultState().compare(Block.WHITE_TERRACOTTA);
    }

    private static void round(String name, Play play) {
        round(name, null, play);
    }

    private static void round(String name, String platform, Play play) {
        Game game = Matches.launch(Matches.mode("bridge"), Matches.platformFor(platform), BridgeRoundTest.fixture());
        FakePlayer red = FakePlayer.connect(instance, new Pos(0.5, 65, 0.5), name + "R");
        FakePlayer blue = FakePlayer.connect(instance, new Pos(2.5, 65, 0.5), name + "B");
        EventNode<Event> routing = Shard.blockRouting();
        MinecraftServer.getGlobalEventHandler().addChild(routing);
        try {
            red.player.setInstance(game.instance(), new Pos(-4.5, 65, 0.5)).join();
            blue.player.setInstance(game.instance(), new Pos(5.5, 65, 0.5)).join();
            assertTrue(game.join(red.player));
            assertTrue(game.join(blue.player));
            await("both seated", () -> Game.of(red.player) == game && Game.of(blue.player) == game);
            for (FakePlayer p : new FakePlayer[]{red, blue}) Polyp.getInstance().clientInfo().setProtocol(p.player, 47);
            BridgeRoundTest.tickUntil(game, "GO", () -> Match.live(game));
            stand(red, new Pos(-5.5, 65, 0.5));
            play.run(game, red, blue);
            game.decide(Outcome.draw(), 1);
        } finally {
            MinecraftServer.getGlobalEventHandler().removeChild(routing);
            if (game.status() == Game.Status.OPEN) game.end(Outcome.aborted());
            red.player.remove();
            blue.player.remove();
        }
    }

    private static void walksIn(String name, Pos from, Pos to, boolean back) {
        round(name, (game, placer, runner) -> {
            stand(runner, from);
            place(game, placer);
            assertTrue(placed(game), name + ": placed clear of the runner");
            move(runner, to, true);
            Point stands = back ? from : to;
            assertTrue(runner.player.getPosition().samePoint(stands), name + ": " + runner.player.getPosition());
            assertEquals(back ? 1 : 0, runner.sent(PlayerPositionAndLookPacket.class).size(), name + " pull-backs");
        });
    }

    @Test
    void aRunnerIsPulledBack() {
        walksIn("Deep", new Pos(-2.5, 65, 1.383), new Pos(-2.5, 65, 1.1022), true);
    }

    @Test
    void aSliverPullsBack() {
        walksIn("Sliver", new Pos(-2.5, 65, 1.571), new Pos(-2.5, 65, 1.2904), true);
    }

    @Test
    void theFaceIsFree() {
        walksIn("Face", new Pos(-2.5, 65, 1.571), new Pos(-2.5, 65, 1.3000000119), false);
    }

    @Test
    void aFallOntoItPullsBack() {
        walksIn("Fall", new Pos(-2.5, 66.016, 0.5), new Pos(-2.5, 65.785, 0.5), true);
    }

    @Test
    void anOccupiedCellRefuses() {
        round("Occupied", (game, placer, runner) -> {
            stand(runner, new Pos(-2.5, 65, 1.246));
            place(game, placer);
            assertTrue(game.shard().getBlock(AT).air());
            assertEquals(0, runner.sent(PlayerPositionAndLookPacket.class).size());
        });
    }

    /** Digs the map block underfoot and falls into the hole only this client sees. */
    private static void refusedUnderfoot(String name, String platform, boolean back) {
        round(name, platform, (game, red, blue) -> {
            BlockVec floor = AT.sub(0, 1, 0);
            Block map = game.shard().getBlock(floor);
            Pos on = new Pos(-2.5, 65, 0.5), in = new Pos(-2.5, 64.9216, 0.5);
            stand(red, on);
            send(red, new ClientPlayerActionPacket(ClientPlayerActionPacket.Status.STARTED_DIGGING, floor, BlockFace.TOP, 0), flying());
            ticks(game, 60);
            send(red, new ClientPlayerActionPacket(ClientPlayerActionPacket.Status.FINISHED_DIGGING, floor, BlockFace.TOP, 0));
            move(red, in, false);
            ticks(game, 1);
            assertEquals(map, game.shard().getBlock(floor), "the map block stands");
            assertTrue(red.player.getPosition().samePoint(back ? on : in), name + ": " + red.player.getPosition());
            assertEquals(back ? 1 : 0, red.sent(PlayerPositionAndLookPacket.class).size(), name + " pull-backs");
        });
    }

    @Test
    void aRefusedBreak() {
        refusedUnderfoot("RefMmc", "minemen", false);
        refusedUnderfoot("RefHyp", "hypixel", true);
    }

    @Test
    void clicksDoNotBreakADig() {
        round("Clicks", (game, red, blue) -> {
            stand(red, new Pos(-2.5, 65, 2.5));
            move(red, new Pos(-2.5, 65, 2.4), true);
            place(game, red);
            assertTrue(placed(game));
            red.player.setItemInMainHand(ItemStack.of(Material.DIAMOND_PICKAXE)
                    .with(DataComponents.ENCHANTMENTS, new EnchantmentList(Map.of(Enchantment.EFFICIENCY, 2))));
            ClientPacket[] clicks = {
                    new ClientPlayerBlockPlacementPacket(PlayerHand.MAIN, AT, BlockFace.SOUTH, 0.5f, 0.5f, 1f, false, false, 2),
                    new ClientUseItemPacket(PlayerHand.MAIN, 3, 0, 0), flying()};
            send(red, new ClientPlayerActionPacket(ClientPlayerActionPacket.Status.STARTED_DIGGING, AT, BlockFace.SOUTH, 0));
            send(red, clicks);
            ticks(game, 4);
            send(red, clicks);
            ticks(game, 1);
            assertTrue(placed(game), "stands until the finish");
            send(red, new ClientPlayerActionPacket(ClientPlayerActionPacket.Status.FINISHED_DIGGING, AT, BlockFace.SOUTH, 0), flying());
            ticks(game, 1);
            assertTrue(game.shard().getBlock(AT).air(), "broke on the finish");
        });
    }
}
