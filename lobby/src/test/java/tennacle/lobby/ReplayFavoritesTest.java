package tennacle.lobby;

import io.github.term4.archipelago.shard.ShardManager;
import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.canvas.screen.Screens;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minestom.server.MinecraftServer;
import net.minestom.server.component.DataComponents;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.event.EventDispatcher;
import net.minestom.server.event.inventory.InventoryPreClickEvent;
import net.minestom.server.inventory.Inventory;
import net.minestom.server.inventory.click.Click;
import net.minestom.server.item.ItemStack;
import net.minestom.server.item.Material;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tennacle.games.watch.Replays;
import tennacle.lobby.menus.MainMenu;
import tennacle.storage.ReplayCatalog;
import tennacle.storage.ReplayStore;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplayFavoritesTest extends HeadlessServerTest {

    @TempDir
    static Path replays;

    private static final Set<String> favorites = ConcurrentHashMap.newKeySet();
    private static final AtomicInteger reads = new AtomicInteger();

    @BeforeAll
    static void wire() {
        LobbyWiring.ensure(instance);
        Replays.install(replays, new Store(), new ShardManager());
        MainMenu.catalog(new Catalog());
    }

    @AfterEach
    void samples() {
        favorites.clear();
        reads.set(0);
    }

    @Test
    void favoriteKeepsTheList() {
        FakePlayer p = FakePlayer.connect(instance, new Pos(80.5, 65, 0.5), "FavKeep");
        try {
            MainMenu.open(p.player);
            press(p, new Click.Left(1)); // the Replays tab
            tick();
            assertTrue(lore(p, 19).contains("Right-click to favorite"), lore(p, 19));

            press(p, new Click.Right(19));
            assertNotEquals(Material.CLOCK, slot(p, 31).material(), "no Loading clock between");
            tick();
            assertNotEquals(Material.CLOCK, slot(p, 31).material(), "no Loading clock between");
            assertTrue(lore(p, 19).contains("Favorite"), lore(p, 19));
            assertEquals(1, reads.get(), "the list read once, not again for the click");
            assertEquals(Set.of("g1"), favorites);
        } finally {
            p.player.remove();
        }
    }

    @Test
    void favoritesHaveTheirOwnView() {
        favorites.add("g2");
        FakePlayer p = FakePlayer.connect(instance, new Pos(82.5, 65, 0.5), "FavView");
        try {
            MainMenu.open(p.player);
            press(p, new Click.Left(1));
            tick();
            press(p, new Click.Left(53));
            tick();
            assertEquals("Favorite Replays", title(p));
            assertTrue(lore(p, 19).contains("Right-click to unfavorite"), lore(p, 19));
            assertEquals(Material.AIR, slot(p, 20).material(), "only the favorite");

            press(p, new Click.Right(19));
            tick();
            assertEquals("No Favorites Yet", name(slot(p, 31)), "an unfavorited game leaves the view");
            press(p, new Click.Left(53));
            tick();
            assertEquals("Replays", title(p));
        } finally {
            p.player.remove();
        }
    }

    private static void tick() {
        MinecraftServer.getSchedulerManager().processTick();
        MinecraftServer.getSchedulerManager().processTickEnd();
    }

    private static void press(FakePlayer p, Click click) {
        // Canvas drops a second press inside its gap as a double click
        try {
            Thread.sleep(250);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        EventDispatcher.call(new InventoryPreClickEvent(Screens.inventory(p.player), p.player, click));
    }

    private static ItemStack slot(FakePlayer p, int slot) {
        Inventory open = Screens.inventory(p.player);
        return open == null ? ItemStack.AIR : open.getItemStack(slot);
    }

    private static String title(FakePlayer p) {
        Inventory open = Screens.inventory(p.player);
        return open == null ? "" : PlainTextComponentSerializer.plainText().serialize(open.getTitle());
    }

    private static String name(ItemStack item) {
        Component name = item.get(DataComponents.CUSTOM_NAME);
        return name == null ? "" : PlainTextComponentSerializer.plainText().serialize(name);
    }

    private static String lore(FakePlayer p, int slot) {
        List<Component> lines = slot(p, slot).get(DataComponents.LORE, List.of());
        return String.join("\n", lines.stream().map(PlainTextComponentSerializer.plainText()::serialize).toList());
    }

    private static ReplayCatalog.Record game(String id) {
        return new ReplayCatalog.Record(id, id, "bridge", "Urban", 1_000, 60_000, List.of(), null, false, true, favorites.contains(id));
    }

    private static final class Catalog implements ReplayCatalog {

        @Override
        public @NotNull CompletableFuture<List<Record>> of(@NotNull UUID player, @NotNull String name, int limit) {
            reads.incrementAndGet();
            return CompletableFuture.completedFuture(List.of(game("g1"), game("g2")));
        }

        @Override
        public @NotNull CompletableFuture<List<Record>> favorites(@NotNull UUID player, @NotNull String name, int limit) {
            return CompletableFuture.completedFuture(favorites.stream().sorted().map(ReplayFavoritesTest::game).toList());
        }
    }

    private static final class Store implements ReplayStore {

        @Override
        public @NotNull CompletableFuture<Void> put(@NotNull Entry entry, byte @NotNull [] bytes) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public @NotNull CompletableFuture<byte[]> bytes(@NotNull String id, @NotNull UUID viewer, boolean staff) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public @NotNull CompletableFuture<Bookmark> bookmark(@NotNull UUID player, @NotNull String id) {
            return CompletableFuture.completedFuture(favorites.add(id) ? Bookmark.ADDED : favorites.remove(id) ? Bookmark.REMOVED : Bookmark.MISSING);
        }
    }
}
