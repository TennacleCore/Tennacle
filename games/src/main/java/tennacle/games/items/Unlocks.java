package tennacle.games.items;

import io.github.term4.grotto.Game;
import io.github.term4.grotto.GameModule;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tennacle.games.Timeline;
import tennacle.games.beds.Beds;

/** Whether an {@link Unlock}'s conditions hold in this game; install after {@link Beds}, which it counts the falls of. */
public final class Unlocks implements GameModule {

    private Game game;
    private int broken;

    public static @NotNull Unlocks of(@NotNull Game game) {
        Unlocks unlocks = game.module(Unlocks.class);
        if (unlocks == null) throw new IllegalStateException("install Unlocks before what reads it");
        return unlocks;
    }

    @Override
    public void install(@NotNull Game game) {
        this.game = game;
        Beds beds = game.module(Beds.class);
        if (beds != null) beds.onFall(team -> broken++);
    }

    /** Open, or met for {@code team} ({@code own bed} reads its bed); never for a disabled one. */
    public boolean met(@NotNull Unlock unlock, @Nullable String team) {
        if (unlock.disabled()) return false;
        if (unlock.anyOf().isEmpty()) return true;
        for (Unlock.Condition condition : unlock.anyOf()) if (met(condition, team)) return true;
        return false;
    }

    public boolean met(@NotNull Unlock.Condition condition, @Nullable String team) {
        return switch (condition) {
            case Unlock.Condition.Beds beds -> beds.count() == Unlock.Condition.Beds.ALL ? Beds.standing(game).isEmpty()
                    : broken >= beds.count();
            case Unlock.Condition.OwnBed ignored -> team != null && !team.isEmpty() && !Beds.stands(game, team);
            case Unlock.Condition.Event event -> {
                Timeline timeline = game.module(Timeline.class);
                yield timeline != null && timeline.fired(event.id());
            }
        };
    }

    /** As a player reads it ("after a bed breaks"), null when open or disabled. */
    public @Nullable String describe(@NotNull Unlock unlock) {
        return unlock.describe(this::label);
    }

    private String label(String event) {
        Timeline timeline = game.module(Timeline.class);
        String label = timeline != null ? timeline.label(event) : null;
        return label != null ? label : event;
    }
}
