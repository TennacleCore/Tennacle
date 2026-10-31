package tennacle.redis;

import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tennacle.net.RateLimiter;

/**
 * A window per key per clock minute, counted in Redis so every API process spends from the same one. While Redis
 * is unreachable each process counts alone rather than refusing every request.
 */
public final class RedisRateLimiter implements RateLimiter {

    private static final Logger LOGGER = LoggerFactory.getLogger(RedisRateLimiter.class);
    private static final long RETRY_MS = 5_000; // each try against a dead Redis costs its connect timeout

    private final Redis redis;
    private final RateLimiter alone = RateLimiter.local();
    private volatile long downUntil;
    private volatile boolean down;

    public RedisRateLimiter(@NotNull Redis redis) {
        this.redis = redis;
    }

    @Override
    public @NotNull Spent spend(@NotNull String key, int perMinute, long now) {
        if (now < downUntil) return alone.spend(key, perMinute, now);
        long minute = now / 60_000;
        String counter = "rate:" + key + ":" + minute;
        long used;
        try {
            used = redis.now(pool -> {
                long count = pool.incr(counter);
                if (count == 1) pool.expire(counter, 120);
                return count;
            });
        } catch (RuntimeException e) {
            downUntil = now + RETRY_MS;
            if (!down) {
                down = true;
                LOGGER.warn("Redis is unreachable: rate limits count per API process until it is back ({})", e.toString());
            }
            return alone.spend(key, perMinute, now);
        }
        if (down) {
            down = false;
            LOGGER.info("Redis is back: rate limits are shared again");
        }
        if (used > perMinute) return new Spent(false, 0, Math.max(1, (minute + 1) * 60 - now / 1000));
        return new Spent(true, (int) (perMinute - used), 0);
    }
}
