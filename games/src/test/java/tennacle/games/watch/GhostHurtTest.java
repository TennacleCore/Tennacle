package tennacle.games.watch;

import io.github.term4.archipelago.replay.Ghost;
import io.github.term4.archipelago.testsupport.FakePlayer;
import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.damage.DamageType;
import net.minestom.server.network.packet.server.play.SoundEffectPacket;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tennacle.games.TestWiring;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GhostHurtTest extends HeadlessServerTest {

    @BeforeAll
    static void wire() {
        TestWiring.ensure(instance);
    }

    @Test
    void aReplayHurtAddsNoSound() {
        instance.loadChunk(0, 0).join();
        Ghost ghost = new Ghost("HurtBody", null, null);
        ghost.setInstance(instance, new Pos(2.5, 42, 0.5)).join();
        FakePlayer watcher = FakePlayer.connect(instance, new Pos(0.5, 42, 0.5), "HurtEar");
        try {
            await("the body in view", () -> ghost.getViewers().contains(watcher.player));
            watcher.sent.clear();
            ghost.damage(DamageType.GENERIC, 0f);
            await("the flash reaches the watcher", () -> !watcher.sent(net.minestom.server.network.packet.server.play.DamageEventPacket.class).isEmpty());
            assertEquals(java.util.List.of(), watcher.sent(SoundEffectPacket.class).stream()
                    .map(s -> s.soundEvent().toString()).toList(), "the recorded cue is the only hurt sound");
        } finally {
            watcher.player.remove();
            ghost.remove();
        }
    }
}
