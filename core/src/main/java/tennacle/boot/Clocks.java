package tennacle.boot;

import net.minestom.server.MinecraftServer;
import net.minestom.server.event.instance.InstanceRegisterEvent;
import net.minestom.server.instance.Clock;

/** Every world's sky stands still unless a world resumes its own clock. */
public final class Clocks {

    private static boolean installed;

    private Clocks() {}

    // Minestom's clock runs by default, and a modern client ticks it along between syncs
    public static synchronized void install() {
        if (installed) return;
        installed = true;
        MinecraftServer.getGlobalEventHandler().addListener(InstanceRegisterEvent.class, e -> {
            Clock clock = e.getInstance().defaultClock();
            if (clock != null) clock.pause();
        });
    }
}
