package tennacle.games.boxing;

import io.github.term4.grotto.Game;
import io.github.term4.grotto.GameModule;
import io.github.term4.grotto.state.StateKey;
import io.github.term4.polyp.api.event.damage.DamageEvent;
import net.minestom.server.codec.Codec;
import org.jetbrains.annotations.NotNull;

import java.util.Set;

/** No damage ever; the hits are {@code Hits}', and {@code Score} decides on them. */
public final class Rules implements GameModule {

    /** The kit's Speed I; {@code -ns} turns it off. */
    public static final StateKey<Boolean> SPEED = StateKey.of("boxing.speed", Codec.BOOLEAN, true);

    @Override
    public void install(@NotNull Game game) {
        game.on(DamageEvent.class, DamageEvent::target, e -> e.amount(0)); // non-melee types are off in the world profile
    }

    @Override
    public @NotNull Set<StateKey<?>> rules() {
        return Set.of(SPEED);
    }
}
