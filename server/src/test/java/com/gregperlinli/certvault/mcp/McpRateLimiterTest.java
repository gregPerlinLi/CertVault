package com.gregperlinli.certvault.mcp;

import com.gregperlinli.certvault.config.properties.McpProperties;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fixed one-minute windows per token
 *
 * @author gregPerlinLi
 */
class McpRateLimiterTest {

    @Test
    void limitsEachTokenPerMinute() {
        McpProperties p = new McpProperties();
        p.setRateLimitPerMinute(2);
        p.setIssueRateLimitPerMinute(1);
        AtomicLong now = new AtomicLong(60_000 * 1000L + 15_000);
        McpRateLimiter limiter = new McpRateLimiter(p, now::get);
        assertEquals(0, limiter.request("a"));
        assertEquals(0, limiter.request("a"));
        long wait = limiter.request("a");
        assertTrue(wait > 0 && wait <= 45, "seconds to the next window: " + wait);
        assertEquals(0, limiter.request("b"), "tokens are counted separately");
        assertEquals(0, limiter.issue("a"), "issuing has its own budget");
        assertTrue(limiter.issue("a") > 0);
        now.addAndGet(45_000);
        assertEquals(0, limiter.request("a"), "a new window");
        p.setRateLimitPerMinute(0);
        for ( int i = 0; i < 10; i++ ) {
            assertEquals(0, limiter.request("a"), "0 disables the limit");
        }
    }
}
