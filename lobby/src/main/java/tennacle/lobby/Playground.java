package tennacle.lobby;

import io.github.term4.polyp.MechanicsKeys;
import io.github.term4.polyp.MechanicsProfile;
import io.github.term4.polyp.config.KeySet;
import io.github.term4.polyp.mechanics.attack.AttackConfig;
import io.github.term4.polyp.mechanics.consumable.ConsumableConfig;
import io.github.term4.polyp.mechanics.consumable.ConsumableTypeConfig;
import io.github.term4.polyp.mechanics.damage.DamageConfig;
import io.github.term4.polyp.mechanics.hunger.HungerConfig;
import io.github.term4.polyp.mechanics.projectile.ProjectileConfig;
import io.github.term4.polyp.mechanics.projectile.types.ProjectileTypeConfig;
import io.github.term4.polyp.vri.VriConfig;
import io.github.term4.polyp.platform.player.Wardrobe;
import tennacle.boot.Mechanics;

import io.github.term4.polyp.tracking.ClientVersion;
import net.minestom.server.MinecraftServer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.GameMode;
import net.minestom.server.entity.Player;
import net.minestom.server.event.GlobalEventHandler;
import net.minestom.server.event.player.AsyncPlayerConfigurationEvent;
import net.minestom.server.instance.InstanceContainer;
import net.minestom.server.potion.TimedPotion;
import net.minestom.server.instance.LightingChunk;
import net.minestom.server.instance.block.Block;
import net.minestom.server.item.ItemStack;
import net.minestom.server.timer.TaskSchedule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;


/**
 * A lobby world and what an arrival wears there. A lobby runs none of the mechanics a game does.
 */
public final class Playground {

    private static final Logger LOGGER = LoggerFactory.getLogger(Playground.class);
    public static final Pos SPAWN = new Pos(0.5, 42, 0.5);

    private Playground() {}

    public static InstanceContainer createWorld() {
        InstanceContainer world = MinecraftServer.getInstanceManager().createInstanceContainer();
        world.setExplosionSupplier(Mechanics.explosions.supplier()); // route instance.explode(...) through the system
        world.setGenerator(unit -> unit.modifier().fillHeight(0, 40, Block.OBSIDIAN));
        world.setChunkSupplier(LightingChunk::new);
        Mechanics.polyp.profiles().setInstance(world, profile());
        return world;
    }

    /** A lobby's mechanics: no fights, damage, hunger, eating, shots, drops or pickups. */
    public static MechanicsProfile profile() {
        return MechanicsProfile.builder()
                .set(MechanicsKeys.ATTACK, AttackConfig.builder().enabled(false).build())
                .set(MechanicsKeys.DAMAGE, DamageConfig.builder().enabledTypes(KeySet.NONE).build())
                .set(MechanicsKeys.HUNGER, HungerConfig.builder().enabled(false).build())
                .set(MechanicsKeys.CONSUMABLES, ConsumableConfig.builder()
                        .defaults(ConsumableTypeConfig.builder().enabled(false).build()).build())
                .set(MechanicsKeys.PROJECTILES, ProjectileConfig.builder()
                        .defaults(ProjectileTypeConfig.builder().enabled(false).build()).build())
                .set(MechanicsKeys.VRI, VriConfig.builder().itemDrop(false).itemPickup(false).build())
                .build();
    }

    public static void installListeners(InstanceContainer world) {
        GlobalEventHandler events = MinecraftServer.getGlobalEventHandler();
        events.addListener(AsyncPlayerConfigurationEvent.class, e -> {
            e.setSpawningInstance(world);
            e.getPlayer().setRespawnPoint(SPAWN);
            logProtocol(e.getPlayer());
        });
        // the lobby dresses every arrival - a login, a game's exit, a rejoin - at spawn, never in config: a player
        // becomes a viewer of its own inventory only after config, and Minestom pushes an item's attribute
        // modifiers (ARMOR...) only for the inventory's viewers
        Wardrobe.install();
        Wardrobe.outfit(world, Playground::outfit);
    }

    /** The lobby body: adventure, nothing worn, nothing carried - a game outfits its own. */
    public static void outfit(Player p) {
        io.github.term4.grotto.Bodies.revive(p); // a death nobody answered arrives here dead, and unviewable with it
        p.setRespawnPoint(SPAWN); // a lobby death lands here, never where a game last put the player
        p.setGameMode(GameMode.ADVENTURE);
        // removed, not cleared: an invisibility potion's hide lifts only on its remove event
        for (TimedPotion effect : List.copyOf(p.getActiveEffects())) p.removeEffect(effect.potion().effect());
        p.setInvisible(false);
        p.getInventory().clear();
        p.setHelmet(ItemStack.AIR);
        p.setChestplate(ItemStack.AIR);
        p.setLeggings(ItemStack.AIR);
        p.setBoots(ItemStack.AIR);
        Hotbar.dress(p);
    }

    // polls until the Via/proxy handshake reveals the protocol (-1 until then), a few tries only
    private static void logProtocol(Player player) {
        if (!Mechanics.polyp.viaConnectionDetails) return;
        final int[] runs = {0};
        MinecraftServer.getSchedulerManager().scheduleTask(() -> {
            if (!player.isOnline()) return TaskSchedule.stop();
            int protocol = Mechanics.polyp.clientInfo().getProtocol(player);
            if (protocol == ClientVersion.UNKNOWN_PROTOCOL) {
                return (++runs[0] >= 3) ? TaskSchedule.stop() : TaskSchedule.tick(20);
            }
            LOGGER.info("{} protocol {}", player.getUsername(), protocol);
            return TaskSchedule.stop();
        }, TaskSchedule.tick(20));
    }
}
