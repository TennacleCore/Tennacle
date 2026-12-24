package tennacle.games;

import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.grotto.Game;
import io.github.term4.grotto.Outcome;
import io.github.term4.polyp.platform.clientmods.Capability;
import io.github.term4.polyp.platform.clientmods.ModContext;
import io.github.term4.polyp.platform.clientmods.mods.ProtocolMod;
import net.minestom.server.MinecraftServer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.event.EventDispatcher;
import net.minestom.server.event.player.PlayerPluginMessageEvent;
import net.minestom.server.network.NetworkBuffer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tennacle.games.matchmaking.Play;
import tennacle.games.matchmaking.Queues;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A player who refuses a game's client rules stays out; one without the mod gets in unless the game says no. */
class ClientRulesTest extends HeadlessServerTest {

    private static final String REFUSED = "Boxing needs the server's rules on. Turn them on in Cuttlefish's settings, or with /cuttlefish server_rules true.";

    @BeforeAll
    static void wire() {
        TestWiring.ensure(instance);
    }

    private static void hello(FakePlayer p, boolean refuses) {
        NetworkBuffer buf = NetworkBuffer.resizableBuffer(64, MinecraftServer.process());
        buf.write(NetworkBuffer.STRING, "test");
        buf.write(NetworkBuffer.VAR_INT, ProtocolMod.PROTOCOL);
        buf.write(NetworkBuffer.STRING.list(), Capability.all().stream().map(Capability::id).toList());
        buf.write(NetworkBuffer.VAR_INT, 0);
        buf.write(NetworkBuffer.BOOLEAN, refuses);
        byte[] data = new byte[(int) buf.writeIndex()];
        buf.copyTo(0, data, 0, data.length);
        EventDispatcher.call(new PlayerPluginMessageEvent(p.player, ProtocolMod.cuttlefish().hello(), data));
    }

    private static Game awaitGame(FakePlayer p) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 10_000;
        while (Game.of(p.player) == null && System.currentTimeMillis() < deadline) {
            MinecraftServer.getSchedulerManager().processTick();
            Thread.sleep(10);
        }
        return Game.of(p.player);
    }

    private static String boxing() { return Matches.mode("boxing").plays().keySet().iterator().next(); }

    @Test
    void refuserStaysOut() throws InterruptedException {
        FakePlayer a = FakePlayer.connect(instance, new Pos(0.5, 65, 40.5), "RulesA");
        FakePlayer b = FakePlayer.connect(instance, new Pos(2.5, 65, 40.5), "RulesB");
        Game game = null;
        try {
            hello(a, true);
            assertEquals(REFUSED, Play.start(a.player, boxing()));
            assertFalse(Queues.waiting(a.player));

            hello(a, false);
            assertNull(Play.start(a.player, boxing()));
            hello(a, true); // turned off while waiting
            assertNull(Play.start(b.player, boxing()), "no mod is no refusal");
            assertFalse(Queues.waiting(a.player));
            assertTrue(Queues.waiting(b.player));

            hello(a, false);
            assertNull(Play.start(a.player, boxing()));
            game = awaitGame(a);
            assertNotNull(game);
            hello(a, true);
            assertEquals(REFUSED, ClientRules.refusal(a.player, List.of(a.player), game));
            assertNotNull(Game.of(a.player), "turned off midway keeps the seat");
        } finally {
            if (game != null && game.status() == Game.Status.OPEN) game.end(Outcome.draw());
            for (FakePlayer p : List.of(a, b)) {
                Queues.dequeue(p.player);
                p.player.remove();
            }
        }
    }

    @Test
    void aGameSetsItsOwn() {
        FakePlayer a = FakePlayer.connect(instance, new Pos(4.5, 65, 40.5), "RulesC");
        try {
            Mode mode = Matches.mode("boxing");
            Ruleset strict = Ruleset.named("t").with("compat/requiresMod", true);
            assertEquals("Boxing needs the Cuttlefish mod, up to date.",
                    ClientRules.refusal(a.player, List.of(a.player), mode, Platform.DEFAULT, strict));
            hello(a, false);
            assertNull(ClientRules.refusal(a.player, List.of(a.player), mode, Platform.DEFAULT, strict));
            hello(a, true);
            assertNotNull(ClientRules.refusal(a.player, List.of(a.player), mode, Platform.DEFAULT, null));
            assertNull(ClientRules.refusal(a.player, List.of(a.player), mode, Platform.DEFAULT,
                    Ruleset.named("t").with("compat/requiredRules", "only()")));
        } finally {
            a.player.remove();
        }
    }

    @Test
    void gamesListedAsTheyName() {
        ModContext boxing = Matches.compat(Matches.mode("boxing"), Platform.DEFAULT, null).modContext(null);
        ModContext listed = Matches.listed().stream().filter(game -> game.id().equals("boxing")).findFirst().orElseThrow();
        assertEquals(boxing, new ModContext(listed.id(), listed.name(), listed.era(), listed.profile()));
        assertEquals(new ModContext.Family("boxing", "Boxing"), listed.family());
        assertEquals(Matches.modes().size(), Matches.listed().size());
    }

    @Test
    void gameNamesItself() {
        ModContext boxing = Matches.compat(Matches.mode("boxing"), Platform.DEFAULT, null).modContext(null);
        assertEquals(new ModContext("boxing", "Boxing", ModContext.Era.LEGACY_18), boxing);
    }
}
