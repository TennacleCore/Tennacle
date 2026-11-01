package tennacle.server;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tennacle.boot.Config;
import tennacle.net.LocalBus;
import tennacle.net.LocalPresence;
import tennacle.net.Network;
import tennacle.redis.Redis;
import tennacle.redis.RedisBus;
import tennacle.redis.RedisPresence;

import java.util.concurrent.TimeUnit;

/** Redis when {@code tennacle.redis.url} is set: the bus and presence every server shares. This server alone otherwise. */
final class Networks {

    private static final Logger LOGGER = LoggerFactory.getLogger(Networks.class);

    private Networks() {}

    /** Before anything subscribes; the returned step closes it. */
    static @NotNull Runnable open() throws InterruptedException {
        String url = Config.value("tennacle.redis.url");
        String server = serverId(url, Config.value("tennacle.server-id"));
        if (url == null) {
            Network.use(new LocalBus(), new LocalPresence(), server);
            LOGGER.info("network: this server alone, as {}", server);
            return () -> Network.bus().close();
        }
        Redis redis = Redis.connect(url);
        RedisBus bus = new RedisBus(redis);
        if (!bus.ready(5, TimeUnit.SECONDS)) LOGGER.warn("the event bus is not subscribed yet");
        Network.use(bus, new RedisPresence(redis), server);
        LOGGER.info("network: redis, as {}", server);
        return () -> {
            bus.close();
            redis.close();
        };
    }

    static @NotNull String serverId(@Nullable String redisUrl, @Nullable String named) {
        if (named != null) return named;
        if (redisUrl != null) {
            throw new IllegalStateException("tennacle.redis.url needs tennacle.server-id: two servers on one id"
                    + " erase each other's presence");
        }
        return "server-1";
    }
}
