package com.sfs.security;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bounded in-process login throttle for usernames that do not exist
 * (10-spec §6.2).
 *
 * <p>Unknown usernames must follow the same 5-failures / 5-minute rhythm as
 * real accounts, otherwise an attacker can enumerate accounts from the 429
 * cadence. The map is an access-ordered LRU capped at 10,000 keys with a
 * 10-minute failure window; every mutation is synchronized so concurrent
 * attempts cannot multiply the threshold.</p>
 */
@Component
public class LoginThrottle {

    public enum Result {
        /** Counted as a normal failed attempt (still 401). */
        FAILURE,
        /** Already inside the 5-minute lock window (must be 429). */
        LOCKED
    }

    private static final int MAX_KEYS = 10_000;
    private static final int MAX_FAILURES = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(5);
    private static final Duration WINDOW_TTL = Duration.ofMinutes(10);

    private final Clock clock;

    private final Map<String, Attempt> attempts = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Attempt> eldest) {
            return size() > MAX_KEYS;
        }
    };

    public LoginThrottle() {
        this(Clock.systemDefaultZone());
    }

    LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /**
     * Records one failed attempt for an unknown username.
     *
     * @return {@link Result#FAILURE} for attempts 1-5 (the 5th starts the lock),
     *         {@link Result#LOCKED} for every attempt inside the lock window.
     */
    public synchronized Result recordFailure(String key) {
        Instant now = clock.instant();
        Attempt attempt = attempts.computeIfAbsent(key == null ? "" : key, ignored -> new Attempt());

        if (attempt.lockedUntil != null) {
            if (now.isBefore(attempt.lockedUntil)) {
                return Result.LOCKED;
            }
            attempt.reset();
        }
        if (attempt.lastFailure != null && !now.isBefore(attempt.lastFailure.plus(WINDOW_TTL))) {
            attempt.reset();
        }

        attempt.failures++;
        attempt.lastFailure = now;
        if (attempt.failures >= MAX_FAILURES) {
            attempt.lockedUntil = now.plus(LOCK_DURATION);
        }
        return Result.FAILURE;
    }

    private static final class Attempt {
        private int failures;
        private Instant lastFailure;
        private Instant lockedUntil;

        private void reset() {
            failures = 0;
            lastFailure = null;
            lockedUntil = null;
        }
    }
}
