package tennacle.lobby.menus;

import net.minestom.server.item.Material;
import org.jetbrains.annotations.NotNull;
import tennacle.games.Mode;
import tennacle.games.sumo.Sumo;
import tennacle.games.practice.Practice;
import tennacle.games.bridge.Bridge;
import tennacle.games.boxing.Boxing;
import tennacle.games.bedwars.BedWars;
import tennacle.games.bedfight.BedFight;

/** The item a mode shows as in menus. */
public final class Icons {

    private Icons() {}

    public static @NotNull Material of(@NotNull Mode mode) {
        return of(mode.name());
    }

    public static @NotNull Material of(@NotNull String mode) {
        if (mode.startsWith(BedWars.ID)) return Material.RED_BED;
        return switch (mode) {
            case Bridge.ID -> Material.BLUE_TERRACOTTA;
            case Sumo.ID -> Material.SLIME_BALL;
            case Boxing.ID -> Material.DIAMOND_SWORD;
            case Practice.ID -> Material.ARMOR_STAND;
            case BedFight.ID -> Material.WHITE_BED;
            default -> Material.PAPER;
        };
    }
}
