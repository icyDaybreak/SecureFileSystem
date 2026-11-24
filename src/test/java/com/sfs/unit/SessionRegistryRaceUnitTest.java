package com.sfs.unit;

import com.sfs.security.ActiveSessionRegistry;
import com.sfs.security.SessionEpochRegistry;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TC-R02c (P4-1-fix, R-2): {@code register} and {@code invalidateAll} must be
 * mutually exclusive per user, otherwise a session can be written into a map
 * that {@code invalidateAll} has already removed from the registry (an orphan
 * map that no later invalidation can reach).
 *
 * <p>The mock session blocks inside {@code getId()}, which is evaluated before
 * the map {@code put}; that is exactly the window from the review §3.2. The
 * invalidator is started while the registrar is blocked and must either wait
 * for the user lock (fixed) or run through (buggy).</p>
 */
class SessionRegistryRaceUnitTest {

    private static final long USER_ID = 7L;

    @Test
    void registerAndInvalidateAllCannotLeaveAnEscapedSession() throws Exception {
        SessionEpochRegistry epochs = new SessionEpochRegistry();
        ActiveSessionRegistry registry = new ActiveSessionRegistry(epochs);

        CountDownLatch idRequested = new CountDownLatch(1);
        CountDownLatch releaseId = new CountDownLatch(1);
        HttpSession session = mock(HttpSession.class);
        when(session.getId()).thenAnswer(invocation -> {
            idRequested.countDown();
            if (!releaseId.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("test did not release the session id");
            }
            return "race-session";
        });

        Thread registrar = new Thread(() -> registry.register(USER_ID, session), "registry-register");
        registrar.start();
        assertTrue(idRequested.await(5, TimeUnit.SECONDS),
                "register must reach the map put (getId) before the invalidator starts");

        Thread invalidator = new Thread(() -> registry.invalidateAll(USER_ID), "registry-invalidate");
        invalidator.start();
        awaitBlockedOrFinished(invalidator);

        releaseId.countDown();
        registrar.join(5000);
        invalidator.join(5000);
        assertFalse(registrar.isAlive(), "register must finish");
        assertFalse(invalidator.isAlive(), "invalidateAll must finish");

        // A later sweep must find nothing: the session was invalidated and the
        // per-user bucket was removed, not left behind as an orphan map.
        registry.invalidateAll(USER_ID);
        verify(session, times(1)).invalidate();

        Field field = ActiveSessionRegistry.class.getDeclaredField("sessionsByUser");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<Long, ?> remaining = (Map<Long, ?>) field.get(registry);
        assertTrue(remaining.isEmpty(), "no per-user bucket may be left behind");
    }

    private static void awaitBlockedOrFinished(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (System.nanoTime() < deadline) {
            Thread.State state = thread.getState();
            if (state == Thread.State.BLOCKED || state == Thread.State.TERMINATED) {
                return;
            }
            Thread.sleep(5);
        }
        fail("invalidateAll did not start");
    }
}
