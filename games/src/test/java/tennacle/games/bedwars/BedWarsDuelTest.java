package tennacle.games.bedwars;

import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.grotto.Game;
import io.github.term4.grotto.Outcome;
import io.github.term4.grotto.modules.flow.Staging;
import io.github.term4.grotto.state.Scope;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tennacle.games.Matches;
import tennacle.games.TestWiring;
import tennacle.looks.Palette;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The temporary Bed Wars duel: by /duel only, its two sides red and green, the teams kept as seated. */
class BedWarsDuelTest extends HeadlessServerTest {

    @BeforeAll
    static void wire() {
        TestWiring.ensure(instance);
    }

    @Test
    void sidesAreRedAndGreen() {
        assertTrue(Matches.launchedFull().contains("bedwars-duel"), "a duel, not a /play fill");
        Game game = Matches.launch(Matches.mode("bedwars-duel"), Matches.platformFor(null), BedWarsRoundTest.fixture());
        try {
            List<String> names = game.roster().teams().stream().map(Palette::name).toList();
            assertEquals(List.of("RED", "GREEN"), names.subList(0, 2), "the first two seat the sides: " + names);
            assertFalse(game.rules().resolve(Scope.GAME, Staging.DRAW), "no redraw: a party stays its side");
        } finally {
            if (game.status() == Game.Status.OPEN) game.end(Outcome.aborted());
        }
    }
}
