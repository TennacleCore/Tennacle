package tennacle.server;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NetworksTest {

    @Test
    void redisNeedsServerId() {
        assertThrows(IllegalStateException.class, () -> Networks.serverId("redis://localhost:6379", null));
        assertEquals("lobby-2", Networks.serverId("redis://localhost:6379", "lobby-2"));
        assertEquals("server-1", Networks.serverId(null, null), "alone, the default stands");
    }
}
