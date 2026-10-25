package tennacle.games.bedwars;

import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.grotto.Game;
import io.github.term4.grotto.Outcome;
import io.github.term4.grotto.modules.flow.Countdown;
import io.github.term4.grotto.roster.Team;
import io.github.term4.grotto.state.Scope;
import io.github.term4.polyp.api.event.item.ItemPickupEvent;
import io.github.term4.polyp.entity.DroppedItemEntity;
import net.minestom.server.coordinate.BlockVec;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.Entity;
import net.minestom.server.event.EventDispatcher;
import net.minestom.server.event.player.PlayerBlockBreakEvent;
import net.minestom.server.event.player.PlayerMoveEvent;
import net.minestom.server.instance.block.Block;
import net.minestom.server.instance.block.BlockFace;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tennacle.games.Bases;
import tennacle.games.Generators;
import tennacle.games.Keepers;
import tennacle.games.Match;
import tennacle.games.Matches;
import tennacle.games.TestWiring;
import tennacle.games.items.Unlock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A side's base in play or not: its forge, what the forge makes, and its keepers. */
class BasesTest extends HeadlessServerTest {

    private static final Pos ROOM = new Pos(0.5, 100, 0.5);

    @BeforeAll
    static void wire() {
        TestWiring.ensure(instance);
    }

    @FunctionalInterface
    private interface Body {
        void run(Game game, FakePlayer a, FakePlayer b, String empty);
    }

    @Test
    void aBaseOpensAtTheBed() {
        round("BaseA", null, (game, fa, fb, empty) -> {
            game.state().set(Scope.team(empty), Bases.OPEN, Unlock.parse("beds 1"));
            settle(game);
            assertEquals(0, keepers(game, empty), "its keepers stay away");
            assertEquals(2, keepers(game, Match.teamOf(game, fa.player)), "a played base keeps its own");
            DroppedItemEntity iron = made(game, empty);
            assertTrue(pickup(fa, iron).isCancelled(), "what it makes lies untouchable");

            String bTeam = Match.teamOf(game, fb.player);
            BlockVec bed = game.arena().marker(BedWars.BED, bTeam).boxes().getFirst().min();
            EventDispatcher.call(new PlayerBlockBreakEvent(fa.player, game.instance(), game.shard().getBlock(bed), Block.AIR,
                    bed, BlockFace.TOP));
            settle(game);
            assertEquals(2, keepers(game, empty), "open: the keepers come up");
            assertFalse(pickup(fa, iron).isCancelled(), "and the forge's stock is anyone's");
        });
    }

    @Test
    void aDisabledBaseRunsNothing() {
        round("BaseD", "disabled", (game, fa, fb, empty) -> {
            settle(game);
            assertEquals(0, keepers(game, empty), "no keepers");
            long until = game.tick() + 60;
            BedWarsRoundTest.tickUntil(game, "three seconds of forge", () -> game.tick() >= until);
            assertEquals(0, lying(game, empty), "no forge");
        });
    }

    private static void round(String name, String preset, Body body) {
        Game game = BedWarsRoundTest.byArrival(Matches.launch(Matches.mode("bedwars-solo"), Matches.platformFor(null),
                BedWarsRoundTest.fixture()));
        game.state().set(Scope.GAME, Countdown.START_AT, 2);
        game.state().set(Scope.GAME, Countdown.FROM, 1);
        // seated by arrival: the third side sits empty
        if (preset != null) game.state().set(Scope.team("3"), Bases.OPEN, Unlock.parse(preset));
        FakePlayer a = FakePlayer.connect(instance, new Pos(0.5, 65, 0.5), name);
        FakePlayer b = FakePlayer.connect(instance, new Pos(0.5, 65, 0.5), name + "F");
        try {
            for (FakePlayer p : List.of(a, b)) {
                p.player.setInstance(game.instance(), ROOM).join();
                assertTrue(Matches.enter(game, List.of(p.player)));
            }
            await("both seated", () -> Game.of(a.player) == game && Game.of(b.player) == game);
            BedWarsRoundTest.live(game);
            String empty = null;
            for (Team team : game.roster().teams()) {
                if (!team.id().equals(Match.teamOf(game, a.player)) && !team.id().equals(Match.teamOf(game, b.player))) empty = team.id();
            }
            assertEquals("3", empty, "the fixture's empty base");
            body.run(game, a, b, empty);
        } finally {
            if (game.status() == Game.Status.OPEN) game.end(Outcome.aborted());
            a.player.remove();
            b.player.remove();
        }
    }

    private static void settle(Game game) {
        long until = game.tick() + 10;
        BedWarsRoundTest.tickUntil(game, "a check", () -> game.tick() >= until);
    }

    private static long keepers(Game game, String team) {
        return game.module(Keepers.class).standing().values().stream().filter(at -> at.group().equals(team)).count();
    }

    private static DroppedItemEntity made(Game game, String team) {
        BedWarsRoundTest.tickUntil(game, "the forge's first drop", () -> lying(game, team) > 0);
        Generators generators = game.module(Generators.class);
        for (Entity e : game.instance().getEntities()) {
            if (e instanceof DroppedItemEntity item && generators.made(item) != null && team.equals(generators.made(item).base())) return item;
        }
        throw new AssertionError("nothing made at " + team);
    }

    private static int lying(Game game, String team) {
        Generators generators = game.module(Generators.class);
        int n = 0;
        for (Entity e : game.instance().getEntities()) {
            if (e instanceof DroppedItemEntity item && generators.made(item) != null && team.equals(generators.made(item).base())) n++;
        }
        return n;
    }

    private static ItemPickupEvent pickup(FakePlayer p, DroppedItemEntity item) {
        assertNotNull(item);
        EventDispatcher.call(new PlayerMoveEvent(p.player, p.player.getPosition().add(0.5, 0, 0), true)); // not idle
        ItemPickupEvent pickup = new ItemPickupEvent(p.player, item);
        EventDispatcher.call(pickup);
        return pickup;
    }
}
