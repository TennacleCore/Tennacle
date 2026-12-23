package tennacle.lobby;

import io.github.term4.canvas.Canvas;
import io.github.term4.grotto.vault.VaultKey;
import net.minestom.server.codec.Codec;
import net.minestom.server.entity.Player;
import org.jetbrains.annotations.NotNull;
import tennacle.PlayerPrefs;
import tennacle.social.Audience;
import tennacle.social.Choice;

/** What a player chose in the lobby's own settings, kept with their preferences. */
public final class Settings {

    public static final Choice LOBBY_CHAT = Choice.of("lobby:chat", Audience.EVERYONE, Audience.PARTY, Audience.NOBODY);

    private static final PlayerPrefs.Entry<String, Boolean> PLAYERS = PlayerPrefs.register(
            VaultKey.of("lobby:players", Codec.STRING, "shown"), "shown"::equals, shown -> shown ? "shown" : "hidden");

    private static final PlayerPrefs.Entry<String, Boolean> LEGACY_LOOK = PlayerPrefs.register(
            VaultKey.of("looks:theme", Codec.STRING, "modern"), "legacy"::equals, legacy -> legacy ? "legacy" : "modern");

    private Settings() {}

    /** Registers the preferences before the first login, so it fetches them, and hands Canvas the look choice. */
    public static void install() {
        Canvas.flatChoice(player -> Boolean.TRUE.equals(LEGACY_LOOK.of(player.getUuid())) ? Boolean.TRUE : null);
    }

    /** The flat look a 1.8 client gets, picked by a newer one. */
    public static boolean legacyLook(@NotNull Player player) {
        return Boolean.TRUE.equals(LEGACY_LOOK.of(player.getUuid()));
    }

    public static void legacyLook(@NotNull Player player, boolean legacy) {
        LEGACY_LOOK.set(player, legacy);
    }

    public static boolean playersShown(@NotNull Player player) {
        Boolean shown = PLAYERS.of(player.getUuid());
        return shown == null || shown;
    }

    public static void playersShown(@NotNull Player player, boolean shown) {
        PLAYERS.set(player, shown);
    }
}
