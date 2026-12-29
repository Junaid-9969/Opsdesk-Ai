package com.opsdesk.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.testsupport.MutableClock;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class LoginRateLimiterTest {

    private static final String IP = "203.0.113.7";
    private static final String EMAIL = "jane@example.com";

    private final MutableClock clock = MutableClock.at("2026-03-02T09:00:00Z");
    private final LoginRateLimiter limiter =
            new LoginRateLimiter(clock, PasswordPolicyTest.propertiesWith(10, 3, Duration.ofMinutes(15)));

    private void fail(String ip, String email, int times) {
        for (int i = 0; i < times; i++) {
            limiter.recordFailure(ip, email);
        }
    }

    @Test
    void anAccountIsLockedAfterTheConfiguredNumberOfFailures() {
        fail(IP, EMAIL, 2);
        assertDoesNotThrow(() -> limiter.check(IP, EMAIL));
        fail(IP, EMAIL, 1);
        ApiException ex = assertThrows(ApiException.class, () -> limiter.check(IP, EMAIL));
        assertEquals(ErrorCode.RATE_LIMITED, ex.code());
        assertTrue(ex.retryAfterSeconds() > 0);
    }

    @Test
    void retryAfterCountsDownToTheEndOfTheWindow() {
        fail(IP, EMAIL, 3);
        clock.advance(Duration.ofMinutes(1));
        ApiException ex = assertThrows(ApiException.class, () -> limiter.check(IP, EMAIL));
        // 14 minutes remain, rounded up by one second
        assertEquals(14L * 60 + 1, ex.retryAfterSeconds().longValue());
    }

    @Test
    void theLockExpiresWhenTheFailuresLeaveTheWindow() {
        fail(IP, EMAIL, 3);
        clock.advance(Duration.ofMinutes(14).plusSeconds(59));
        assertThrows(ApiException.class, () -> limiter.check(IP, EMAIL));
        clock.advance(Duration.ofSeconds(1));
        assertDoesNotThrow(() -> limiter.check(IP, EMAIL));
    }

    @Test
    void theWindowSlidesInsteadOfResettingAllAtOnce() {
        limiter.recordFailure(IP, EMAIL);
        clock.advance(Duration.ofMinutes(5));
        limiter.recordFailure(IP, EMAIL);
        clock.advance(Duration.ofMinutes(5));
        limiter.recordFailure(IP, EMAIL);
        assertThrows(ApiException.class, () -> limiter.check(IP, EMAIL)); // three failures within 10 minutes
        clock.advance(Duration.ofMinutes(5)); // the first failure is now exactly one window old
        assertDoesNotThrow(() -> limiter.check(IP, EMAIL));
    }

    @Test
    void aSuccessfulSignInClearsTheAccountCounter() {
        fail(IP, EMAIL, 2);
        limiter.recordSuccess(EMAIL);
        fail(IP, EMAIL, 2);
        assertDoesNotThrow(() -> limiter.check(IP, EMAIL));
    }

    @Test
    void accountsAreCountedIndependently() {
        fail(IP, EMAIL, 3);
        assertThrows(ApiException.class, () -> limiter.check(IP, EMAIL));
        assertDoesNotThrow(() -> limiter.check(IP, "other@example.com"));
    }

    @Test
    void anAddressIsLimitedAtFourTimesTheAccountLimit() {
        for (int i = 0; i < 11; i++) {
            limiter.recordFailure(IP, "user" + i + "@example.com");
        }
        assertDoesNotThrow(() -> limiter.check(IP, "fresh@example.com"));
        limiter.recordFailure(IP, "user11@example.com");
        ApiException ex = assertThrows(ApiException.class, () -> limiter.check(IP, "fresh@example.com"));
        assertEquals(ErrorCode.RATE_LIMITED, ex.code());
        assertDoesNotThrow(() -> limiter.check("198.51.100.9", "fresh@example.com"));
    }

    @Test
    void aSuccessfulSignInDoesNotLiftTheAddressLimit() {
        for (int i = 0; i < 12; i++) {
            limiter.recordFailure(IP, "user" + i + "@example.com");
        }
        limiter.recordSuccess("user0@example.com");
        assertThrows(ApiException.class, () -> limiter.check(IP, "fresh@example.com"));
    }

    @Test
    void anUnknownAddressIsHandled() {
        fail(null, EMAIL, 3);
        assertThrows(ApiException.class, () -> limiter.check(null, EMAIL));
        assertDoesNotThrow(() -> limiter.check(null, "other@example.com"));
    }
}
