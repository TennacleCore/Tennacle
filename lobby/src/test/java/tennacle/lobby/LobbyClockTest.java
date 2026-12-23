package tennacle.lobby;

import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import net.minestom.server.MinecraftServer;
import net.minestom.server.instance.InstanceContainer;
import org.junit.jupiter.api.Test;
import tennacle.boot.Clocks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class LobbyClockTest extends HeadlessServerTest {

    @Test
    void skiesStandStill() {
        InstanceContainer before = MinecraftServer.getInstanceManager().createInstanceContainer();
        Clocks.install();
        InstanceContainer after = MinecraftServer.getInstanceManager().createInstanceContainer();
        try {
            long start = after.getTime();
            for (int i = 0; i < 40; i++) {
                before.tick(System.currentTimeMillis());
                after.tick(System.currentTimeMillis());
            }
            assertNotEquals(0, before.getTime(), "Minestom's clock runs by default");
            assertEquals(start, after.getTime());
        } finally {
            MinecraftServer.getInstanceManager().unregisterInstance(before);
            MinecraftServer.getInstanceManager().unregisterInstance(after);
        }
    }
}
