package tennacle.games.bridge;

import io.github.term4.archipelago.shard.Shard;
import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.grotto.Game;
import io.github.term4.grotto.Outcome;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minestom.server.MinecraftServer;
import net.minestom.server.component.DataComponents;
import net.minestom.server.coordinate.BlockVec;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.Player;
import net.minestom.server.entity.PlayerHand;
import net.minestom.server.event.Event;
import net.minestom.server.event.EventDispatcher;
import net.minestom.server.event.EventNode;
import net.minestom.server.event.player.PlayerPacketEvent;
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
import net.minestom.server.network.packet.server.play.SystemChatPacket;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tennacle.games.Match;
import tennacle.games.Matches;
import tennacle.games.TestWiring;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A dig through the packet path: the server's own timing never reads as a refused break. */
class DigTimingTest extends HeadlessServerTest {

    private static final ItemStack PICKAXE = ItemStack.of(Material.DIAMOND_PICKAXE)
            .with(DataComponents.ENCHANTMENTS, new EnchantmentList(Map.of(Enchantment.EFFICIENCY, 2)));

    @BeforeAll
    static void wire() {
        TestWiring.ensure(instance);
    }

    private static List<String> chat(FakePlayer p) {
        return p.sent(SystemChatPacket.class).stream()
                .<String>map(c -> PlainTextComponentSerializer.plainText().serialize(c.message())).toList();
    }

    private static void send(FakePlayer p, ClientPacket packet) {
        MinecraftServer.getGlobalEventHandler().call(new PlayerPacketEvent(p.player, packet));
    }

    private static void dig(FakePlayer p, ClientPlayerActionPacket.Status status, BlockVec at) {
        send(p, new ClientPlayerActionPacket(status, at, BlockFace.TOP, 0));
    }

    // the harness ticks no players, and the server's late finish rides the player tick
    private static void ticks(Game game, int n) {
        for (int i = 0; i < n; i++) {
            long until = game.tick() + 1;
            BridgeRoundTest.tickUntil(game, "a tick", () -> game.tick() >= until);
            for (Player p : game.instance().getPlayers()) EventDispatcher.call(new PlayerTickEvent(p));
        }
    }

    private interface Digging {
        void run(Game game, FakePlayer red, BlockVec at);
    }

    private static void scenario(String name, Digging digging, boolean breaks) {
        Game game = Matches.launch(Matches.mode("bridge"), Matches.platformFor(null), BridgeRoundTest.fixture());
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
            BridgeRoundTest.tickUntil(game, "GO", () -> Match.live(game));
            red.player.teleport(new Pos(-3.5, 65, 2.5)).join();
            BlockVec at = new BlockVec(-3, 65, 0);
            red.player.setItemInMainHand(ItemStack.of(Material.WHITE_TERRACOTTA, 8));
            send(red, new ClientPlayerBlockPlacementPacket(PlayerHand.MAIN, at.sub(0, 1, 0), BlockFace.TOP,
                    0.5f, 1f, 0.5f, false, false, 1));
            ticks(game, 2);
            assertEquals(Block.WHITE_TERRACOTTA, game.shard().getBlock(at).defaultState(), "placed; chat " + chat(red));
            red.player.setItemInMainHand(PICKAXE);
            red.sent.clear();
            digging.run(game, red, at);
            // a short finish waits out the server's count: 24 ticks off the ground in this harness
            for (int i = 0; i < 30 && !game.shard().getBlock(at).isAir(); i++) ticks(game, 1);
            ticks(game, 2);
            assertFalse(chat(red).stream().anyMatch(l -> l.contains("can't break")), name + ": " + chat(red));
            assertEquals(breaks, game.shard().getBlock(at).isAir(), name + " breaks");
            game.decide(Outcome.draw(), 1);
        } finally {
            MinecraftServer.getGlobalEventHandler().removeChild(routing);
            if (game.status() == Game.Status.OPEN) game.end(Outcome.aborted());
            red.player.remove();
            blue.player.remove();
        }
    }

    @Test
    void aFullDigBreaks() {
        scenario("Full", (game, red, at) -> {
            dig(red, ClientPlayerActionPacket.Status.STARTED_DIGGING, at);
            ticks(game, 3);
            dig(red, ClientPlayerActionPacket.Status.FINISHED_DIGGING, at);
        }, true);
    }

    @Test
    void anEarlyFinishWaits() {
        scenario("Early", (game, red, at) -> {
            dig(red, ClientPlayerActionPacket.Status.STARTED_DIGGING, at);
            ticks(game, 1);
            dig(red, ClientPlayerActionPacket.Status.FINISHED_DIGGING, at);
        }, true);
    }

    @Test
    void aStartlessFinishIsQuiet() {
        scenario("Lone", (game, red, at) -> dig(red, ClientPlayerActionPacket.Status.FINISHED_DIGGING, at), false);
    }
}
