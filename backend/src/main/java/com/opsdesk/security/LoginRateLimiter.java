package com.opsdesk.security;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.config.OpsDeskProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Sliding-window limiter for failed sign-ins: after {@code login-max-failures} failures within
 * {@code login-window} the account (and, with a higher limit, the client address) is refused until the oldest
 * failure leaves the window.
 *
 * <p>The counters live in memory, so with several backend instances each instance counts on its own. That still
 * multiplies an attacker's budget by the instance count at worst, which is acceptable here; a shared limiter
 * (for example in Redis) is the upgrade path when that stops being true. A successful sign-in clears the account's
 * counter. Locking is temporary by design: an attacker can slow a victim down for one window but never lock the
 * account permanently.
 */
@Component
public class LoginRateLimiter {

    private static final int IP_LIMIT_MULTIPLIER = 4;
    private static final int CLEANUP_THRESHOLD = 10_000;

    private final Clock clock;
    private final int maxFailures;
    private final Duration window;
    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    public LoginRateLimiter(Clock clock, OpsDeskProperties properties) {
        this.clock = clock;
        this.maxFailures = Math.max(1, properties.security().loginMaxFailures());
        this.window = properties.security().loginWindow();
    }

    /** Throws RATE_LIMITED (HTTP 429 with Retry-After) when the account or the address is over its limit. */
    public void check(String clientIp, String normalizedEmail) {
        Instant now = clock.instant();
        long wait = Math.max(
                retryAfterSeconds(accountKey(normalizedEmail), maxFailures, now),
                retryAfterSeconds(ipKey(clientIp), maxFailures * IP_LIMIT_MULTIPLIER, now));
        if (wait > 0) {
            throw ApiException.rateLimited("Too many failed sign-in attempts. Please try again later.", wait);
        }
    }

    public void recordFailure(String clientIp, String normalizedEmail) {
        Instant now = clock.instant();
        add(accountKey(normalizedEmail), now);
        add(ipKey(clientIp), now);
        if (failures.size() > CLEANUP_THRESHOLD) {
            evictExpired(now);
        }
    }

    public void recordSuccess(String normalizedEmail) {
        failures.remove(accountKey(normalizedEmail));
    }

    private void add(String key, Instant now) {
        Deque<Instant> queue = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (queue) {
            prune(queue, now);
            queue.addLast(now);
        }
    }

    private long retryAfterSeconds(String key, int limit, Instant now) {
        Deque<Instant> queue = failures.get(key);
        if (queue == null) {
            return 0;
        }
        synchronized (queue) {
            prune(queue, now);
            if (queue.size() < limit) {
                return 0;
            }
            Instant releasedAt = queue.peekFirst().plus(window);
            return Math.max(1, Duration.between(now, releasedAt).toSeconds() + 1);
        }
    }

    private void prune(Deque<Instant> queue, Instant now) {
        Instant cutoff = now.minus(window);
        while (!queue.isEmpty() && !queue.peekFirst().isAfter(cutoff)) {
            queue.pollFirst();
        }
    }

    private void evictExpired(Instant now) {
        failures.entrySet().removeIf(entry -> {
            Deque<Instant> queue = entry.getValue();
            synchronized (queue) {
                prune(queue, now);
                return queue.isEmpty();
            }
        });
    }

    private static String accountKey(String email) {
        return "acct:" + email;
    }

    private static String ipKey(String ip) {
        return "ip:" + (ip == null ? "unknown" : ip);
    }
}
