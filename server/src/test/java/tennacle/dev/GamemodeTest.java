package tennacle.dev;

import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.grotto.Game;
import io.github.term4.grotto.Outcome;
import io.github.term4.grotto.vault.MemoryVault;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minestom.server.MinecraftServer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.GameMode;
import net.minestom.server.network.packet.server.play.SystemChatPacket;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tennacle.PlayerPrefs;
import tennacle.access.Access;
import tennacle.access.Role;
import tennacle.games.Matches;
import tennacle.server.ServerWiring;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GamemodeTest extends HeadlessServerTest {

    @BeforeAll
    static void wire() {
        ServerWiring.ensure(instance);
        MemoryVault vault = new MemoryVault();
        PlayerPrefs.vault(() -> vault);
    }

    private static List<String> run(FakePlayer p, String command) {
        p.sent.clear();
        MinecraftServer.getCommandManager().execute(p.player, command);
        return p.sent(SystemChatPacket.class).stream()
                .map(c -> PlainTextComponentSerializer.plainText().serialize(c.message())).toList();
    }

    private static boolean said(List<String> lines, String text) {
        return lines.stream().anyMatch(l -> l.contains(text));
    }

    @Test
    void othersNeedAMod() throws InterruptedException {
        FakePlayer builder = FakePlayer.connect(instance, new Pos(60.5, 65, 60.5), "GmtBuild");
        FakePlayer mod = FakePlayer.connect(instance, new Pos(62.5, 65, 60.5), "GmtMod");
        FakePlayer a = FakePlayer.connect(instance, new Pos(64.5, 65, 60.5), "GmtA");
        FakePlayer b = FakePlayer.connect(instance, new Pos(66.5, 65, 60.5), "GmtB");
        Game game = null;
        Access.everyone(Set.of());
        try {
            Access.role(builder.player.getUuid(), Role.BUILDER).join();
            Access.role(mod.player.getUuid(), Role.MOD).join();

            assertTrue(said(run(builder, "gmc GmtA"), "You can set only your own gamemode."));
            assertEquals(GameMode.SURVIVAL, a.player.getGameMode());
            run(builder, "gmc");
            assertEquals(GameMode.CREATIVE, builder.player.getGameMode(), "their own still works");

            run(mod, "gmc GmtA");
            assertEquals(GameMode.CREATIVE, a.player.getGameMode());
            run(mod, "gms GmtA");

            game = Matches.start(Matches.mode("sumo"), Matches.platformFor(null), List.of(List.of(a.player), List.of(b.player)));
            long deadline = System.currentTimeMillis() + 4000;
            while ((Game.of(a.player) == null || Game.of(b.player) == null) && System.currentTimeMillis() < deadline) {
                MinecraftServer.getSchedulerManager().processTick();
                Thread.sleep(10);
            }
            GameMode seated = a.player.getGameMode();
            assertTrue(said(run(mod, "gmc GmtA"), "GmtA is in a game, so their gamemode stays."));
            assertEquals(seated, a.player.getGameMode());
        } finally {
            Access.everyone(Set.of("tennacle.staff.*"));
            if (game != null && game.status() == Game.Status.OPEN) game.end(Outcome.aborted());
            builder.player.remove();
            mod.player.remove();
            a.player.remove();
            b.player.remove();
        }
    }
}
