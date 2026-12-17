package tennacle.games;

import tennacle.social.party.Parties;
import tennacle.games.matchmaking.Duels;
import tennacle.games.matchmaking.Queues;
import tennacle.games.watch.Spectators;
import tennacle.looks.GameSounds;
import tennacle.looks.TabStats;
import tennacle.games.sumo.Sumo;

import io.github.term4.archipelago.shard.ShardManager;
import io.github.term4.archipelago.testsupport.MechanicsBoot;
import io.github.term4.polyp.platform.player.PacketDelay;
import io.github.term4.polyp.platform.player.PolypPlayer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.instance.InstanceContainer;
import net.minestom.server.network.player.GameProfile;
import net.minestom.server.network.player.PlayerConnection;
import org.jetbrains.annotations.Nullable;

/** One wiring for every game test in the shared headless server - installs are not re-runnable. The lobby's is
 *  {@code LobbyWiring}, over this one. */
public final class TestWiring {

    private static boolean wired;

    private TestWiring() {}

    public static synchronized void ensure(InstanceContainer lobby) {
        if (wired) return;
        wired = true;
        tennacle.access.Access.everyone(java.util.Set.of("tennacle.staff.*")); // the tests drive the dev tools too
        tennacle.boot.Mechanics.polyp = MechanicsBoot.ensure();
        tennacle.boot.Mechanics.polyp.playerFactory = Undelayed::new;
        // the fork's placement rules before the fluid wrappers, as Mechanics.install orders them: a wrapper over
        // nothing answers a support-loss update with the block unchanged, and a ladder would never fall
        org.everbuild.blocksandstuff.blocks.BlockPlacementRuleRegistrations.registerDefault();
        // the harness boots mechanics without the systems Mechanics.install() adds
        io.github.term4.polyp.mechanics.blocks.BlocksSystem.install(tennacle.boot.Mechanics.polyp);
        tennacle.boot.Mechanics.containers = io.github.term4.polyp.mechanics.containers.ContainerSystem.install(
                tennacle.boot.Mechanics.polyp, io.github.term4.polyp.presets.vanilla18.Containers.config());
        tennacle.boot.Mechanics.mobs = io.github.term4.polyp.mechanics.mobs.MobsSystem.install(
                tennacle.boot.Mechanics.polyp, io.github.term4.polyp.presets.vanilla18.Mobs.config());
        tennacle.boot.Mechanics.fluids = io.github.term4.polyp.mechanics.fluids.FluidSystem.install(
                tennacle.boot.Mechanics.polyp, io.github.term4.polyp.presets.vanilla18.Fluids.config());
        tennacle.boot.Mechanics.attribution();
        io.github.term4.archipelago.shard.ShardTabList.install(); // the server's tab list: spawn/entry order is tested
        io.github.term4.polyp.platform.player.PlayerNames.visible(io.github.term4.archipelago.shard.ShardTabList::listed);
        ShardManager shards = new ShardManager();
        Matches.install(lobby, new Pos(0.5, 65, 0.5), shards);
        tennacle.audit.Audit.install(shards);
        tennacle.commands.Commands.install();
        Duels.install();
        tennacle.social.SocialModule.install();
        Queues.install();
        tennacle.games.matchmaking.Play.install();
        tennacle.games.watch.SpectateCommands.register();
        Spectators.install();
        Rooms.install();
        tennacle.games.RulesCommands.register();
        tennacle.games.MapCommand.register();
        tennacle.games.imports.HypixelLayouts.install();
        tennacle.games.imports.LayoutVisibility.install();
        TabStats.register();
        GameSounds.register();
        tennacle.GameIds.install(Matches.grotto(), "tennacle-dev-secret");
        Sumo.install();
        tennacle.games.boxing.Boxing.install();
        tennacle.games.practice.Practice.install();
        tennacle.games.bridge.Bridge.install();
        tennacle.games.bedfight.BedFight.install();
        tennacle.games.bedwars.BedWars.install();
        LobbyCommands.register();
        Parties.cues(GameSounds::lobby);
    }

    /** A fake client never answers, so a preset's packet delay would hold all it is sent; Polyp tests the delay. */
    private static final class Undelayed extends PolypPlayer {
        private Undelayed(PlayerConnection connection, GameProfile profile) {
            super(connection, profile);
        }

        @Override
        public void packetDelay(@Nullable PacketDelay delay) {}
    }

    /** The attack system, with no detection: only what a test hands it goes through. */
    public static synchronized io.github.term4.polyp.mechanics.attack.AttackSystem attacks() {
        var polyp = tennacle.boot.Mechanics.polyp;
        var installed = polyp.module(io.github.term4.polyp.mechanics.attack.AttackSystem.class);
        return installed != null ? installed
                : io.github.term4.polyp.mechanics.attack.AttackSystem.install(polyp, (node, sink) -> {});
    }
}
