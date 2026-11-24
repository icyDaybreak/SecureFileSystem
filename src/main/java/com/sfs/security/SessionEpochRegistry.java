package com.sfs.security;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Per-user credential generation ("epoch") and the per-user lock shared by the
 * sign-in, session registration and bulk invalidation paths (P4-1-fix).
 *
 * <p>R-1: a login reads the epoch before it reads the user row. A password
 * change bumps the epoch after the new hash is stored. The sign-in path
 * re-reads the epoch under the same per-user lock that
 * {@link ActiveSessionRegistry} uses for {@code register}/{@code invalidateAll};
 * a mismatch fails closed with 401 before any session or security context is
 * created.</p>
 *
 * <p>The epoch map only gets an entry when a password is actually changed, so
 * authentication attempts for unknown or never-changed usernames do not grow
 * it. Everything is process-local: the fix assumes a single application
 * instance (a multi-instance deployment would move the epoch to a DB column,
 * which needs DDL and is out of scope for P4-1-fix).</p>
 */
@Component
public class SessionEpochRegistry {

    /**
     * Fixed stripe array instead of an unbounded lock map. A collision only
     * serializes two unrelated users; it never breaks correctness because all
     * paths for one user derive the same stripe from the same user id.
     */
    private static final int LOCK_STRIPES = 256;

    private final Object[] userLocks = new Object[LOCK_STRIPES];
    private final ConcurrentHashMap<String, AtomicLong> epochs = new ConcurrentHashMap<>();

    public SessionEpochRegistry() {
        for (int i = 0; i < userLocks.length; i++) {
            userLocks[i] = new Object();
        }
    }

    /**
     * Current generation for a normalized username; {@code 0} when the user
     * never changed the password. Deliberately does not create an entry:
     * authentication runs for arbitrary attacker-supplied names.
     */
    public long currentEpoch(String username) {
        AtomicLong epoch = epochs.get(normalize(username));
        return epoch == null ? 0L : epoch.get();
    }

    /**
     * Advances the generation after a new password hash has been stored and
     * returns the new value.
     */
    public long bumpEpoch(String username) {
        return epochs.computeIfAbsent(normalize(username), ignored -> new AtomicLong())
                .incrementAndGet();
    }

    /**
     * The lock guarding sign-in epoch comparison, session registration and
     * bulk invalidation for one user. Keyed by user id because
     * {@code invalidateAll} only receives the id.
     */
    public Object lockFor(long userId) {
        return userLocks[Math.floorMod(Long.hashCode(userId), userLocks.length)];
    }

    /** Runs the action while holding the user lock (reentrant for the JVM). */
    public void runWithUserLock(long userId, Runnable action) {
        synchronized (lockFor(userId)) {
            action.run();
        }
    }

    private static String normalize(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }
}
