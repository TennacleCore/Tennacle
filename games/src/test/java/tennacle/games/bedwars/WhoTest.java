package tennacle.games.bedwars;

import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.grotto.Game;
import io.github.term4.grotto.Outcome;
import io.github.term4.grotto.modules.flow.Countdown;
import io.github.term4.grotto.state.Scope;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minestom.server.MinecraftServer;
import net.minestom.server.command.builder.condition.CommandCondition;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.network.packet.server.play.DeclareCommandsPacket;
import net.minestom.server.network.packet.server.play.SystemChatPacket;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tennacle.games.HiddenNames;
import tennacle.games.Matches;
import tennacle.games.TestWiring;
import tennacle.games.Who;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WhoTest extends HeadlessServerTest {

    private static final Pos ROOM = new Pos(0.5, 100, 0.5);

    @BeforeAll
    static void wire() {
        TestWiring.ensure(instance);
    }

    @Test
    void whoKeepsTheVeil() {
        Game game = BedWarsRoundTest.byArrival(Matches.launch(Matches.mode("bedwars-solo"), Matches.platformFor(null),
                BedWarsRoundTest.fixture()));
        game.state().set(Scope.GAME, Countdown.START_AT, 3); // two of three: still filling
        game.state().set(Scope.GAME, Countdown.FROM, 1);
        game.state().set(Scope.GAME, HiddenNames.HIDDEN, true);
        FakePlayer a = FakePlayer.connect(instance, new Pos(0.5, 65, 0.5), "WhoA");
        FakePlayer b = FakePlayer.connect(instance, new Pos(0.5, 65, 0.5), "WhoB");
        try {
            for (FakePlayer p : List.of(a, b)) {
                p.player.setInstance(game.instance(), ROOM).join();
                assertTrue(Matches.enter(game, List.of(p.player)));
            }
            await("both seated", () -> Game.of(a.player) == game && Game.of(b.player) == game);

            Component filling = who(a);
            String plain = PlainTextComponentSerializer.plainText().serialize(filling);
            assertTrue(plain.startsWith("ONLINE: "), plain);
            assertTrue(plain.contains("WhoA"), "you read yourself: " + plain);
            assertFalse(plain.contains("WhoB"), "a stranger stays veiled: " + plain);
            assertTrue(filling.children().getFirst().hasDecoration(TextDecoration.BOLD), "ONLINE: is bold");
            assertTrue(filling.children().stream().skip(1).noneMatch(c -> c.hasDecoration(TextDecoration.BOLD)), "the names are not");

            game.state().set(Scope.GAME, Countdown.START_AT, 2);
            BedWarsRoundTest.live(game);
            String live = PlainTextComponentSerializer.plainText().serialize(who(a));
            assertEquals(2, live.split(", ").length, live);
            assertTrue(live.contains("WhoA") && live.contains("WhoB"), "once it plays, the real names: " + live);
        } finally {
            if (game.status() == Game.Status.OPEN) game.end(Outcome.aborted());
            a.player.remove();
            b.player.remove();
        }
    }

    @Test
    void gameCommandsOnlyInAGame() {
        Game game = BedWarsRoundTest.byArrival(Matches.launch(Matches.mode("bedwars-solo"), Matches.platformFor(null),
                BedWarsRoundTest.fixture()));
        FakePlayer a = FakePlayer.connect(instance, new Pos(0.5, 65, 0.5), "WhoMap");
        CommandCondition map = MinecraftServer.getCommandManager().getCommand("map").getCondition();
        try {
            assertFalse(map.canUse(a.player, null), "the lobby lists no /map");
            a.sent.clear();
            assertFalse(map.canUse(a.player, "map"));
            assertTrue(chat(a).contains("Unknown command"), "typed there, it reads as unknown");

            a.player.setInstance(game.instance(), ROOM).join();
            a.sent.clear();
            assertTrue(Matches.enter(game, List.of(a.player)));
            await("seated", () -> Game.of(a.player) == game);
            assertTrue(map.canUse(a.player, null), "a seat lists it");
            assertFalse(a.sent(DeclareCommandsPacket.class).isEmpty(), "the seat re-sends the list");
        } finally {
            if (game.status() == Game.Status.OPEN) game.end(Outcome.aborted());
            a.player.remove();
        }
    }

    private static String chat(FakePlayer p) {
        return String.join("\n", p.sent(SystemChatPacket.class).stream()
                .map(line -> PlainTextComponentSerializer.plainText().serialize(line.message())).toList());
    }

    private static Component who(FakePlayer p) {
        p.sent.clear();
        Who.who(p.player);
        SystemChatPacket line = p.sent(SystemChatPacket.class).stream().reduce((x, y) -> y).orElse(null);
        assertNotNull(line, "a line came back");
        return line.message();
    }
}
