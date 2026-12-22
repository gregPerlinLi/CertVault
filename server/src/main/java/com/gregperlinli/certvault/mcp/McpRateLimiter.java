package com.gregperlinli.certvault.mcp;

import com.gregperlinli.certvault.config.properties.McpProperties;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Per API token limits on MCP calls, counted in fixed one-minute windows on each replica.
 * <p>
 * The limits guard against a runaway agent, not against an attacker (who would use the REST API anyway), so they
 * are not shared between replicas.
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
@Component
public class McpRateLimiter {

    private static final long WINDOW_MS = 60_000;

    private final McpProperties properties;

    private final LongSupplier clock;

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    public McpRateLimiter(McpProperties properties) {
        this(properties, System::currentTimeMillis);
    }

    McpRateLimiter(McpProperties properties, LongSupplier clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Count a request to the MCP endpoint
     *
     * @param tokenUuid API token
     * @return seconds until the next window when the limit is reached, else 0
     */
    public long request(String tokenUuid) {
        return hit("r:" + tokenUuid, properties.getRateLimitPerMinute());
    }

    /**
     * Count a call issuing or renewing a certificate
     *
     * @param tokenUuid API token
     * @return seconds until the next window when the limit is reached, else 0
     */
    public long issue(String tokenUuid) {
        return hit("i:" + tokenUuid, properties.getIssueRateLimitPerMinute());
    }

    private long hit(String key, int limit) {
        if ( limit <= 0 ) {
            return 0;
        }
        long now = clock.getAsLong();
        long start = now - now % WINDOW_MS;
        if ( windows.size() > 10_000 ) {
            windows.values().removeIf(w -> w.start < start);
        }
        Window w = windows.compute(key, (k, old) -> old == null || old.start != start ? new Window(start, 1)
                : new Window(start, old.count + 1));
        return w.count > limit ? Math.max(1, (start + WINDOW_MS - now + 999) / 1000) : 0;
    }

    private record Window(long start, int count) {
    }
}
