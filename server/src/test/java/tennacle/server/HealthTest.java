package tennacle.server;

import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import net.minestom.server.event.EventDispatcher;
import net.minestom.server.event.server.ServerTickMonitorEvent;
import net.minestom.server.monitoring.TickMonitor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HealthTest extends HeadlessServerTest {

    @Test
    void silentTickReadsStalled() {
        Health.install();
        EventDispatcher.call(new ServerTickMonitorEvent(new TickMonitor(10, 0)));
        long now = System.currentTimeMillis();

        assertEquals("ok", Health.state(now));
        assertTrue(Health.serving(Health.state(now)));
        assertEquals("stalled", Health.state(now + 6_000));
        assertFalse(Health.serving(Health.state(now + 6_000)));
    }
}
