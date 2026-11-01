package tennacle.boot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigTest {

    private static final String KEY = "tennacle.test-secret";

    @Test
    void blankSecretFailsBoot() {
        try {
            System.setProperty(KEY, " ");
            assertNull(Config.value(KEY), "a plain value still reads blank as unset");
            IllegalStateException failed = assertThrows(IllegalStateException.class, () -> Config.secret(KEY));
            assertTrue(failed.getMessage().contains("-D" + KEY), failed.getMessage());

            System.setProperty(KEY, "s3cret");
            assertEquals("s3cret", Config.secret(KEY));
        } finally {
            System.clearProperty(KEY);
        }
        assertNull(Config.secret(KEY));
    }
}
