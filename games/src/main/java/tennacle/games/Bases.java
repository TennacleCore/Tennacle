package tennacle.games;

import io.github.term4.grotto.Game;
import io.github.term4.grotto.GameModule;
import io.github.term4.grotto.modules.flow.Phases;
import io.github.term4.grotto.roster.Team;
import io.github.term4.grotto.state.Scope;
import io.github.term4.grotto.state.StateKey;
import io.github.term4.polyp.api.event.item.ItemPickupEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tennacle.games.items.Unlock;
import tennacle.games.items.Unlocks;

import java.util.HashSet;
import java.util.Set;

/**
 * Which sides' bases are in play, as {@link #OPEN} set on a side's team scope. A disabled base runs no forge and
 * has no keepers. One that opens later runs its forge from the start, but what it makes lies untouchable and its
 * keepers stay away until it opens. Install after {@link Unlocks}, {@link Generators} and {@link Keepers}.
 */
public final class Bases implements GameModule {

    public static final StateKey<Unlock> OPEN = StateKey.of("base.open", Unlock.CODEC, Unlock.ALLOWED);

    private static final String CHECK = "bases:check";
    private static final long EVERY = 5;

    private final Set<String> closed = new HashSet<>();
    private Game game;
    private Unlocks unlocks;

    @Override
    public @NotNull Set<StateKey<?>> rules() {
        return Set.of(OPEN);
    }

    public static @Nullable Bases of(@NotNull Game game) {
        return game.module(Bases.class);
    }

    @Override
    public void install(@NotNull Game game) {
        this.game = game;
        unlocks = Unlocks.of(game);
        Phases phases = game.module(Phases.class);
        game.state().alarms().register(CHECK, (tick, payload) -> {
            game.state().alarms().arm(CHECK, tick + EVERY);
            check();
        });
        if (phases == null || Phases.is(game, Match.LIVE)) start();
        else phases.onEnter(Match.LIVE, g -> start());
        game.on(ItemPickupEvent.class, ItemPickupEvent::getPlayer, e -> {
            Generators generators = game.module(Generators.class);
            Generators.Generator made = generators != null ? generators.made(e.item()) : null;
            if (made != null && made.base() != null && !open(made.base())) e.setCancelled(true);
        });
    }

    /** Whether {@code team}'s base is in play now. */
    public boolean open(@NotNull String team) {
        return unlocks.met(unlock(team), team);
    }

    /** Whether {@code team}'s base never comes into play: no forge at all. */
    public boolean disabled(@NotNull String team) {
        return unlock(team).disabled();
    }

    private Unlock unlock(String team) {
        return game.rules().resolve(Scope.team(team), OPEN);
    }

    private void start() {
        check();
        game.state().alarms().arm(CHECK, game.tick() + EVERY);
    }

    // every side, every check: a rule changed mid-game takes as well
    private void check() {
        Keepers keepers = game.module(Keepers.class);
        for (Team team : game.roster().teams()) {
            boolean open = open(team.id());
            if (open == !closed.contains(team.id())) continue;
            if (open) closed.remove(team.id());
            else closed.add(team.id());
            if (keepers == null) continue;
            if (open) keepers.open(team.id());
            else keepers.close(team.id(), disabled(team.id()));
        }
    }
}
