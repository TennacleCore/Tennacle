package tennacle.games;

import io.github.term4.grotto.Game;
import io.github.term4.polyp.platform.compatibility.CompatConfig;
import io.github.term4.polyp.platform.compatibility.CompatState;
import io.github.term4.polyp.platform.player.PolypPlayer;
import net.minestom.server.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;

/**
 * Who a game keeps out over its client rules: a player who turned them off in Cuttlefish, and with
 * {@code compat/requiresMod} a modern player without the mod. Both are the game's ({@code compat/requiredRules}).
 */
public final class ClientRules {

    private ClientRules() {}

    /** Why {@code side} can't play {@code mode}, as {@code me} reads it; null when they can. */
    public static @Nullable String refusal(@NotNull Player me, @NotNull Collection<Player> side, @NotNull Mode mode,
                                           @NotNull Platform platform, @Nullable Ruleset live) {
        return refusal(me, side, mode.title(), Matches.compat(mode, platform, live));
    }

    /** {@link #refusal(Player, Collection, Mode, Platform, Ruleset)} for a game under way. */
    public static @Nullable String refusal(@NotNull Player me, @NotNull Collection<Player> side, @NotNull Game game) {
        Mode mode = Matches.modeOf(game);
        return mode == null ? null : refusal(me, side, mode.title(), Matches.compat(game));
    }

    private static @Nullable String refusal(Player me, Collection<Player> side, String title, @Nullable CompatConfig there) {
        for (Player player : side) {
            CompatState.Barred barred = player instanceof PolypPlayer p ? p.compat().barred(there) : null;
            if (barred == null) continue;
            boolean mine = player == me;
            return switch (barred) {
                case REFUSES -> mine
                        ? title + " needs the server's rules on. Turn them on in Cuttlefish's settings, or with /cuttlefish server_rules true."
                        : player.getUsername() + " has the server's rules off in Cuttlefish, and " + title + " needs them on.";
                case LACKS -> mine
                        ? title + " needs the Cuttlefish mod, up to date."
                        : player.getUsername() + " doesn't have the Cuttlefish mod, or an old one, and " + title + " needs it.";
            };
        }
        return null;
    }
}
