package com.sfs.security;

import com.sfs.dto.ApiException;
import com.sfs.dto.AuthResult;
import com.sfs.entity.User;
import com.sfs.mapper.UserMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Session lifecycle for authentication (10-spec §6.3):
 *
 * <ul>
 *   <li>login: rotate the session id before storing the authenticated context
 *       (session-fixation protection, S-09) and register the session;</li>
 *   <li>logout: invalidate the server-side session and expire the cookie;</li>
 *   <li>password change: invalidate every session of the user;</li>
 *   <li>R-07: every authenticated business request re-reads {@code users.status};
 *       a disabled account is rejected on the next request and all of its
 *       sessions are invalidated immediately.</li>
 * </ul>
 *
 * <p>Credential verification itself stays in the service layer; this class only
 * owns servlet session mechanics and the per-request account-status gate.</p>
 */
@Component
public class SessionAuthManager {

    private static final String STATUS_ACTIVE = "ACTIVE";

    private final SecurityContextRepository securityContextRepository;
    private final ActiveSessionRegistry sessionRegistry;
    private final SessionEpochRegistry sessionEpochRegistry;
    private final UserMapper userMapper;

    public SessionAuthManager(SecurityContextRepository securityContextRepository,
                              ActiveSessionRegistry sessionRegistry,
                              SessionEpochRegistry sessionEpochRegistry,
                              UserMapper userMapper) {
        this.securityContextRepository = securityContextRepository;
        this.sessionRegistry = sessionRegistry;
        this.sessionEpochRegistry = sessionEpochRegistry;
        this.userMapper = userMapper;
    }

    public void signIn(AuthResult result, HttpServletRequest request, HttpServletResponse response) {
        AuthenticatedUser user = result.user();
        // R-1: compare the credential generation and, if unchanged, create the
        // session inside the same per-user lock that register/invalidateAll
        // use. A password change therefore either wins before this block (the
        // epoch differs -> fail closed) or invalidates the freshly registered
        // session when it runs its own invalidateAll afterwards.
        sessionEpochRegistry.runWithUserLock(user.id(), () -> {
            if (sessionEpochRegistry.currentEpoch(user.username()) != result.epoch()) {
                // No session is created and no security context is written.
                throw ApiException.authenticationFailed();
            }

            HttpSession session = request.getSession(false);
            if (session != null) {
                request.changeSessionId();
            } else {
                session = request.getSession(true);
            }

            Authentication authentication =
                    UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            securityContextRepository.saveContext(context, request, response);

            sessionRegistry.register(user.id(), request.getSession(false));
        });
    }

    public void signOut(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            sessionRegistry.remove(session);
            try {
                session.invalidate();
            } catch (IllegalStateException alreadyInvalid) {
                // Already invalid; still clear the context and cookie.
            }
        }
        SecurityContextHolder.clearContext();
        expireSessionCookie(response);
    }

    /** Called after a successful password change; also clears the current context. */
    public void invalidateAllSessions(long userId, HttpServletResponse response) {
        sessionRegistry.invalidateAll(userId);
        SecurityContextHolder.clearContext();
        expireSessionCookie(response);
    }

    /**
     * Returns the authenticated principal only while the account is still
     * ACTIVE (R-07). The status is read from the database on every business
     * request; there is deliberately no TTL cache: a disable must be effective
     * on the very next request. A stale session is invalidated for every
     * session of that user, then the caller sees 401.
     */
    public AuthenticatedUser requireCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser user)) {
            throw ApiException.unauthenticated();
        }
        User row = userMapper.findById(user.id());
        if (row == null || !STATUS_ACTIVE.equals(row.getStatus())) {
            // R-07: clean up every session of the disabled account. The current
            // request still completes with the frozen 401 body.
            sessionRegistry.invalidateAll(user.id());
            SecurityContextHolder.clearContext();
            throw ApiException.unauthenticated();
        }
        return user;
    }

    private static void expireSessionCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from("JSESSIONID", "")
                .path("/")
                .maxAge(Duration.ZERO)
                .httpOnly(true)
                .sameSite("Lax")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
