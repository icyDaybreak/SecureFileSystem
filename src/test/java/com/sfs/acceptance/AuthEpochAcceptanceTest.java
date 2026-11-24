package com.sfs.acceptance;

import com.sfs.dto.ApiException;
import com.sfs.dto.AuthResult;
import com.sfs.dto.LoginRequest;
import com.sfs.dto.PasswordChangeRequest;
import com.sfs.security.SessionAuthManager;
import com.sfs.service.AuthService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * TC-R06b (P4-1-fix): a login that was validated with the OLD password must
 * not be able to register a session after the password changed.
 *
 * <p>This is the deterministic sequence from
 * {@code docs/reviews/P4-1-并发安全复核.md} §3.1/§7: authenticate with the old
 * password, change the password, invalidate all sessions, then sign in with
 * the previously returned authentication result. The sign-in must be rejected
 * with 401 and must not create a session or write the security context.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthEpochAcceptanceTest extends AcceptanceTestSupport {

    @Autowired
    private AuthService authService;

    @Autowired
    private SessionAuthManager sessionAuthManager;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void oldPasswordLoginCannotSurvivePasswordChange() throws Exception {
        String username = uniqueUsername("epoch");
        String oldPassword = generatedPassword();
        String newPassword = generatedPassword();
        register(username, oldPassword);

        // t0: the attacker's login verifies the old password and captures the
        // credential generation before the password changes.
        AuthResult pending = authService.authenticate(
                new LoginRequest(username, oldPassword), "127.0.0.1", "tc-r06b");
        assertNotNull(pending, "old password must authenticate before the change");

        // t1..t2: the victim changes the password and every session is invalidated.
        authService.changePassword(
                new PasswordChangeRequest(oldPassword, newPassword), pending.user());
        sessionAuthManager.invalidateAllSessions(
                pending.user().id(), new MockHttpServletResponse());

        // t3..t5: the pending login must fail closed instead of registering a
        // session based on a credential generation that no longer exists.
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        ApiException rejected = assertThrows(ApiException.class,
                () -> sessionAuthManager.signIn(pending, request, response),
                "a login validated with the old password must not register after the change");

        assertEquals(401, rejected.status(), "stale credential generation must be a 401");
        assertNull(request.getSession(false), "rejected sign-in must not create a session");
        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "rejected sign-in must not write the security context");
    }
}
