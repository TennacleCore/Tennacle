package tennacle.lobby;

import net.minestom.server.MinecraftServer;
import net.minestom.server.entity.EntityType;
import tennacle.games.Matches;
import tennacle.games.Mode;
import tennacle.games.matchmaking.Queues;
import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.canvas.npc.Npc;
import io.github.term4.canvas.screen.Screens;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.coordinate.Vec;
import net.minestom.server.entity.PlayerHand;
import net.minestom.server.event.EventDispatcher;
import net.minestom.server.event.player.PlayerEntityInteractEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class NpcClickTest extends HeadlessServerTest {

    @BeforeAll
    static void wire() {
        LobbyWiring.ensure(instance);
        if (Npcs.standing().isEmpty()) Npcs.install();
    }

    private static String countOver(String game) {
        Npc npc = Npcs.standing().entrySet().stream().filter(e -> e.getValue().name().equals(game)).findFirst().orElseThrow().getKey();
        return npc.entity().getInstance().getEntities().stream()
                .filter(e -> e.getEntityType() == EntityType.ARMOR_STAND && e.getCustomName() != null
                        && e.getPosition().withY(0).distance(npc.entity().getPosition().withY(0)) < 0.1)
                .map(e -> PlainTextComponentSerializer.plainText().serialize(e.getCustomName()))
                .filter(text -> text.contains("Player")).findFirst().orElseThrow();
    }

    @Test
    void theLineShowsOverTheHead() {
        Mode mode = Matches.mode("boxing");
        FakePlayer p = FakePlayer.connect(instance, new Pos(0.5, 65, 3.5), "NpcLine");
        try {
            String before = countOver(mode.banner());
            assertFalse(before.contains("Queuing"), before);
            assertNull(Queues.enqueue(p.player, mode.plays().keySet().iterator().next(), null, null, "Again"));
            MinecraftServer.getSchedulerManager().processTick();
            assertEquals(before + "  1 Queuing", countOver(mode.banner()));
            Queues.leave(p.player);
            MinecraftServer.getSchedulerManager().processTick();
            assertEquals(before, countOver(mode.banner()));
        } finally {
            p.player.remove();
        }
    }

    @Test
    void aClickOpensTheGamesMenu() {
        Map<Npc, Npcs.Spec> standing = Npcs.standing();
        assertFalse(standing.isEmpty(), "an NPC per kind of game");
        var first = standing.entrySet().iterator().next();
        FakePlayer p = FakePlayer.connect(instance, new Pos(0.5, 65, 3.5), "NpcClick");
        try {
            EventDispatcher.call(new PlayerEntityInteractEvent(p.player, first.getKey().entity(), PlayerHand.MAIN, Vec.ZERO));
            assertEquals(first.getValue().name(),
                    PlainTextComponentSerializer.plainText().serialize(Screens.inventory(p.player).getTitle()));
        } finally {
            p.player.remove();
        }
    }
}
