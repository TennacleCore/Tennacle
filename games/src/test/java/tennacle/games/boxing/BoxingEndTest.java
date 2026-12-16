package tennacle.games.boxing;

import io.github.term4.polyp.api.event.attack.AttackAppliedEvent;
import java.util.concurrent.atomic.AtomicBoolean;
import io.github.term4.polyp.mechanics.attack.AttackSnapshot;
import io.github.term4.polyp.mechanics.attack.AttackSystem;
import net.minestom.server.event.EventListener;
import tennacle.games.Match;
import tennacle.games.Matches;
import tennacle.games.Ruleset;
import tennacle.games.TestWiring;

import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.grotto.Game;
import io.github.term4.grotto.Outcome;
import io.github.term4.grotto.modules.outcome.Score;
import io.github.term4.grotto.roster.Slot;
import io.github.term4.grotto.state.Scope;
import net.minestom.server.MinecraftServer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.potion.PotionEffect;
import net.minestom.server.potion.TimedPotion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A score ending eliminates nobody, so the losing side has to fall on the decision or it stands there hittable. */
class BoxingEndTest extends HeadlessServerTest {

    private static AttackSystem attacks;

    @BeforeAll
    static void wire() {
        TestWiring.ensure(instance);
        attacks = TestWiring.attacks();
    }

    // the game clock runs off the scheduler, so anything on an alarm needs ticks pumped at it
    private static void awaitTicking(String what, Supplier<Boolean> done) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 4000;
        while (!done.get() && System.currentTimeMillis() < deadline) {
            MinecraftServer.getSchedulerManager().processTick();
            Thread.sleep(10);
        }
        assertTrue(done.get(), what);
    }

    private static Game awaitGame(FakePlayer p) throws InterruptedException {
        awaitTicking("the duel seated " + p.player.getUsername(), () -> Game.of(p.player) != null);
        return Game.of(p.player);
    }

    private static boolean lands(FakePlayer attacker, FakePlayer target) {
        AtomicBoolean hit = new AtomicBoolean();
        var listener = EventListener.builder(AttackAppliedEvent.class).handler(e -> hit.set(true)).build();
        MinecraftServer.getGlobalEventHandler().addListener(listener);
        try {
            target.player.teleport(attacker.player.getPosition().add(1, 0, 0)).join();
            attacks.apply(new AttackSnapshot(attacker.player, target.player, null));
        } finally {
            MinecraftServer.getGlobalEventHandler().removeListener(listener);
        }
        return hit.get();
    }

    @Test
    void reachingTheHitTargetDropsTheLoser() throws InterruptedException {
        FakePlayer a = FakePlayer.connect(instance, new Pos(0.5, 65, 0.5), "BoxWin");
        FakePlayer b = FakePlayer.connect(instance, new Pos(2.5, 65, 2.5), "BoxLose");
        Game game = null;
        try {
            MinecraftServer.getCommandManager().execute(a.player, "duel BoxLose boxing");
            MinecraftServer.getCommandManager().execute(b.player, "duel accept BoxWin");
            game = awaitGame(a);
            assertNotNull(game, "the duel launched");
            // a long linger keeps the game open past the ghosting, so the teardown cannot race the assertions
            Matches.modify(game, Ruleset.named("linger").rule("flow.end.linger", "200"));

            Game live = game;
            awaitTicking("GO", () -> Match.live(live));
            assertTrue(lands(a, b), "a fair hit lands");
            Slot seat = game.roster().slotOf(a.player);
            assertNotNull(seat);
            game.state().set(Scope.slot(seat.index()), Boxing.HITS, game.rules().resolve(seat, Score.TARGET));
            Game decided = game;
            awaitTicking("the score decided it", () -> decided.decided() != null);
            awaitTicking("the loser goes down", () -> b.player.isFlying());
            assertFalse(decided.isGhost(b.player), "still a body for the fall");
            assertFalse(lands(a, b), "the winner hits a body that is down");
            assertFalse(lands(b, a), "the loser swings back");
            awaitTicking("and ghosts out of the fight", () -> decided.isGhost(b.player));
            assertFalse(a.player.isFlying(), "the winner stays on their feet");
        } finally {
            if (game != null && game.status() == Game.Status.OPEN) game.end(Outcome.draw());
            a.player.remove();
            b.player.remove();
        }
    }

    @Test
    void speedOneByDefault() throws InterruptedException {
        speed("boxing", "BoxSpd", "BoxSpd2", a -> {
            TimedPotion speed = a.player.getEffect(PotionEffect.SPEED);
            assertNotNull(speed);
            assertEquals(0, speed.potion().amplifier());
        });
    }

    @Test
    void noSpeedFlag() throws InterruptedException {
        speed("boxing -ns", "BoxNs", "BoxNs2", a -> assertNull(a.player.getEffect(PotionEffect.SPEED)));
    }

    private static void speed(String request, String an, String bn, java.util.function.Consumer<FakePlayer> check) throws InterruptedException {
        FakePlayer a = FakePlayer.connect(instance, new Pos(0.5, 65, 0.5), an);
        FakePlayer b = FakePlayer.connect(instance, new Pos(2.5, 65, 2.5), bn);
        Game game = null;
        try {
            MinecraftServer.getCommandManager().execute(a.player, "duel " + bn + " " + request);
            MinecraftServer.getCommandManager().execute(b.player, "duel accept " + an);
            game = awaitGame(a);
            Game g = game;
            awaitTicking("the kit landed", () -> !a.player.getInventory().getItemStack(0).isAir() || g.status() != Game.Status.OPEN);
            check.accept(a);
        } finally {
            if (game != null && game.status() == Game.Status.OPEN) game.end(Outcome.draw());
            a.player.remove();
            b.player.remove();
        }
    }
}
