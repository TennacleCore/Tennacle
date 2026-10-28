package tennacle.games;

import io.github.term4.grotto.Game;
import io.github.term4.grotto.modules.flow.Staging;
import io.github.term4.grotto.roster.Slot;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.minestom.server.entity.Player;
import org.jetbrains.annotations.NotNull;
import tennacle.Msg;
import tennacle.commands.AppCommand;
import tennacle.commands.Commands;

/** {@code /who}: the players in your game, each as you read them; a stranger's alias while the game fills. */
public final class Who {

    private Who() {}

    public static void register() {
        AppCommand cmd = Commands.player("who", "List the players in your game.");
        cmd.setDefaultExecutor((sender, ctx) -> {
            if (sender instanceof Player p) who(p);
        });
        Commands.register(cmd);
    }

    public static void who(@NotNull Player me) {
        Game game = TeamChat.gameOf(me);
        if (game == null) {
            Msg.fail(me, "You're not in a game.");
            return;
        }
        me.sendMessage(line(game, me));
    }

    static @NotNull Component line(@NotNull Game game, @NotNull Player viewer) {
        TextComponent.Builder line = Component.text().append(Component.text("ONLINE: ", NamedTextColor.AQUA, TextDecoration.BOLD));
        boolean sided = !Staging.unsided(game);
        boolean first = true;
        for (Player member : game.members()) {
            Slot seat = game.roster().slotOf(member);
            if (seat == null) continue;
            if (!first) line.append(Component.text(", ", NamedTextColor.GRAY));
            first = false;
            line.append(name(game, viewer, member, sided ? game.roster().team(seat.team()).color() : NamedTextColor.GRAY));
        }
        return line.build();
    }

    private static Component name(Game game, Player viewer, Player member, TextColor color) {
        String alias = HiddenNames.aliasFor(game, viewer, member);
        return alias != null ? Component.text(alias, NamedTextColor.GRAY, TextDecoration.OBFUSCATED)
                : Component.text(member.getUsername(), color);
    }
}
