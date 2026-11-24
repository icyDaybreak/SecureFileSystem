package com.sfs.security;

import jakarta.servlet.http.HttpSession;
import org.springframework.context.ApplicationListener;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks live sessions per user so a password change can invalidate every
 * session of that user immediately (10-spec §6.3).
 *
 * <p>Spring's {@code SessionRegistry} only marks a session expired and relies on
 * {@code ConcurrentSessionFilter} to log it out on the next request. The
 * acceptance test asserts the {@link HttpSession} itself becomes invalid, so we
 * keep the real session objects and call {@code invalidate()}.</p>
 *
 * <p>Bounded by the number of active sessions; entries are removed on logout,
 * password change, session destruction and at latest on timeout.</p>
 */
@Component
public class ActiveSessionRegistry implements ApplicationListener<HttpSessionDestroyedEvent> {

    private final Map<Long, Map<String, HttpSession>> sessionsByUser = new ConcurrentHashMap<>();
    private final SessionEpochRegistry sessionEpochRegistry;

    public ActiveSessionRegistry(SessionEpochRegistry sessionEpochRegistry) {
        this.sessionEpochRegistry = sessionEpochRegistry;
    }

    public void register(long userId, HttpSession session) {
        if (session == null) {
            return;
        }
        // R-2: the same per-user lock as invalidateAll, so a session can never
        // be written into a map that bulk invalidation already removed.
        synchronized (sessionEpochRegistry.lockFor(userId)) {
            sessionsByUser.computeIfAbsent(userId, ignored -> new ConcurrentHashMap<>())
                    .put(session.getId(), session);
        }
    }

    public void remove(HttpSession session) {
        if (session == null) {
            return;
        }
        for (Map<String, HttpSession> sessions : sessionsByUser.values()) {
            sessions.remove(session.getId());
        }
    }

    /** Invalidates every session of the user, including the current one. */
    public void invalidateAll(long userId) {
        // R-2: mutually exclusive with register for the same user.
        synchronized (sessionEpochRegistry.lockFor(userId)) {
            Map<String, HttpSession> sessions = sessionsByUser.get(userId);
            if (sessions == null) {
                return;
            }
            try {
                for (HttpSession session : sessions.values()) {
                    try {
                        session.invalidate();
                    } catch (IllegalStateException alreadyInvalid) {
                        // Already timed out or logged out; nothing to do.
                    }
                }
            } finally {
                // Invalidate BEFORE removing (review §8-a): an unexpected
                // failure must not leave the remaining sessions untracked.
                sessionsByUser.remove(userId, sessions);
            }
        }
    }

    @Override
    public void onApplicationEvent(HttpSessionDestroyedEvent event) {
        remove(event.getSession());
    }
}
