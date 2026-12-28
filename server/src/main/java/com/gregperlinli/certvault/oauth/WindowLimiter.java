package com.gregperlinli.certvault.oauth;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts events per key in fixed windows, in memory on each replica
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
class WindowLimiter {

    private record Window(long start, int count) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    private final long length;

    WindowLimiter(Duration window) {
        this.length = window.toMillis();
    }

    /** Count an event; false once there are more than the limit in this window */
    boolean allow(String key, int limit) {
        long start = start();
        if ( windows.size() > 10_000 ) {
            windows.values().removeIf(w -> w.start < start);
        }
        return windows.compute(key, (k, w) -> w == null || w.start != start ? new Window(start, 1)
                : new Window(start, w.count + 1)).count <= limit;
    }

    /** Whether the limit is already reached, without counting */
    boolean exhausted(String key, int limit) {
        Window w = windows.get(key);
        return w != null && w.start == start() && w.count >= limit;
    }

    private long start() {
        long now = System.currentTimeMillis();
        return now - now % length;
    }
}
