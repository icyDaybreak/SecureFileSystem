package com.sfs.service;

import com.sfs.audit.AuditActions;
import com.sfs.dto.ApiException;
import com.sfs.dto.AuthResult;
import com.sfs.dto.LoginRequest;
import com.sfs.dto.PasswordChangeRequest;
import com.sfs.dto.RegisterRequest;
import com.sfs.dto.SessionUserView;
import com.sfs.dto.UserCreatedView;
import com.sfs.entity.User;
import com.sfs.mapper.UserMapper;
import com.sfs.security.AuthenticatedUser;
import com.sfs.security.LoginThrottle;
import com.sfs.security.SessionEpochRegistry;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Registration, credential verification and password change (10-spec §3.5,
 * §6.1, §6.2).
 *
 * <p>All authentication decisions live here: input validation, user lookup,
 * lock check, BCrypt comparison, failure counters and audit. The controller only
 * binds JSON and delegates session mechanics to {@code SessionAuthManager}.</p>
 */
@Service
public class AuthService {

    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-z0-9_.-]{4,32}$");
    private static final int MAX_USERNAME_LENGTH = 32;
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int LOCK_MINUTES = 5;

    private static final String ROLE_USER = "USER";
    private static final String STATUS_ACTIVE = "ACTIVE";

    private static final String USERNAME_FORMAT_MESSAGE =
            "用户名须为 4-32 位字母、数字、下划线、点或短横线";
    private static final String PASSWORD_FORMAT_MESSAGE = "口令至少 8 位且同时包含字母与数字";
    private static final String DUPLICATE_USERNAME_MESSAGE = "用户名已被使用";
    private static final String BAD_OLD_PASSWORD_MESSAGE = "原口令错误";
    private static final String INVALID_BODY_MESSAGE = "请求不合法";

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    /**
     * Authentication events go through {@code AuditService} so that the
     * fail-open wrapper (log and continue when the audit store rejects a row)
     * also covers login, lockout, logout and password-change events. D-01 was
     * filed because this class used to call {@code AuditWriter} directly, which
     * left the credential path fail-closed while every other event was
     * fail-open.
     */
    private final AuditService auditService;
    private final LoginThrottle loginThrottle;
    private final SessionEpochRegistry sessionEpochRegistry;

    /**
     * Per-key locks so concurrent attempts for the same username cannot race
     * past the 5-failure threshold (10-spec §6.2). A small fixed stripe array
     * avoids an unbounded lock map; collisions only serialize unrelated logins.
     */
    private final Object[] loginLocks = new Object[64];

    public AuthService(UserMapper userMapper,
                       PasswordEncoder passwordEncoder,
                       AuditService auditService,
                       LoginThrottle loginThrottle,
                       SessionEpochRegistry sessionEpochRegistry) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.loginThrottle = loginThrottle;
        this.sessionEpochRegistry = sessionEpochRegistry;
        for (int i = 0; i < loginLocks.length; i++) {
            loginLocks[i] = new Object();
        }
    }

    public UserCreatedView register(RegisterRequest request) {
        if (request == null) {
            throw ApiException.badRequest(INVALID_BODY_MESSAGE);
        }
        String username = normalizeUsername(request.username());
        validateUsername(username);
        validatePassword(request.password());

        if (userMapper.findByUsername(username) != null) {
            throw ApiException.badRequest(DUPLICATE_USERNAME_MESSAGE);
        }

        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(ROLE_USER);
        user.setStatus(STATUS_ACTIVE);
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException uniqueViolation) {
            // The database unique key is the authority; a concurrent insert
            // must map to the same 400 as the pre-check.
            throw ApiException.badRequest(DUPLICATE_USERNAME_MESSAGE);
        }
        return new UserCreatedView(Objects.requireNonNull(user.getId(), "generated id"), username, ROLE_USER);
    }

    /**
     * Verifies credentials and records the login audit events. Returns the
     * principal together with the credential generation read before the lookup;
     * session creation, id rotation and the generation re-check happen in the
     * controller via {@code SessionAuthManager}.
     */
    public AuthResult authenticate(LoginRequest request, String sourceIp, String userAgent) {
        if (request == null || request.username() == null || request.password() == null) {
            throw ApiException.badRequest(INVALID_BODY_MESSAGE);
        }
        String username = normalizeUsername(request.username());
        // R-1: read the credential generation BEFORE the user row. A password
        // change that lands while BCrypt runs must therefore be visible to
        // signIn as an epoch mismatch.
        long epoch = sessionEpochRegistry.currentEpoch(username);
        String throttleKey = truncate(username);
        String actorName = auditActorName(username);

        if (username.length() > MAX_USERNAME_LENGTH) {
            // R-3: never truncate an over-long login name into an existing
            // account. Same frozen 401 body as bad credentials (no new status
            // code, so the length limit is not an extra observable difference).
            // No row lookup or BCrypt runs, and the throttle is not touched.
            auditFailure(null, actorName, sourceIp, userAgent, "BAD_CREDENTIALS");
            throw ApiException.authenticationFailed();
        }

        synchronized (lockFor(throttleKey)) {
            User user = userMapper.findByUsername(username);
            LocalDateTime now = LocalDateTime.now();

            if (user == null) {
                LoginThrottle.Result result = loginThrottle.recordFailure(throttleKey);
                if (result == LoginThrottle.Result.LOCKED) {
                    auditLocked(null, actorName, sourceIp, userAgent);
                    throw ApiException.accountLocked();
                }
                auditFailure(null, actorName, sourceIp, userAgent, "BAD_CREDENTIALS");
                throw ApiException.authenticationFailed();
            }

            if (user.getLockedUntil() != null && now.isBefore(user.getLockedUntil())) {
                // Locked accounts answer 429 even with the correct password and
                // never extend the lock window (10-spec §6.2).
                auditLocked(user.getId(), actorName, sourceIp, userAgent);
                throw ApiException.accountLocked();
            }
            if (user.getLockedUntil() != null) {
                // Lock expired: reset the counter before this first attempt.
                userMapper.resetLoginFailures(user.getId());
                user.setFailedAttempts(0);
                user.setLockedUntil(null);
            }

            if (!STATUS_ACTIVE.equals(user.getStatus())) {
                auditFailure(user.getId(), actorName, sourceIp, userAgent, "ACCOUNT_DISABLED");
                // Same body as wrong password: disabled status must not leak.
                throw ApiException.authenticationFailed();
            }

            if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
                int failedAttempts = user.getFailedAttempts() + 1;
                LocalDateTime lockedUntil = failedAttempts >= MAX_FAILED_ATTEMPTS
                        ? now.plusMinutes(LOCK_MINUTES)
                        : null;
                userMapper.recordLoginFailure(user.getId(), failedAttempts, lockedUntil);
                auditFailure(user.getId(), actorName, sourceIp, userAgent, "BAD_CREDENTIALS");
                throw ApiException.authenticationFailed();
            }

            userMapper.resetLoginFailures(user.getId());
            auditSuccess(user.getId(), user.getUsername(), sourceIp, userAgent);
            return new AuthResult(
                    new AuthenticatedUser(user.getId(), user.getUsername(), user.getRole()), epoch);
        }
    }

    /**
     * Verifies the old password and stores the new BCrypt hash. Session
     * invalidation is triggered by the controller after this returns.
     *
     * <p>Audit (10-spec §5.1): success {@code PASSWORD_CHANGE/SUCCESS}; a wrong
     * old password {@code FAILURE/BAD_OLD_PASSWORD}; an invalid new password
     * {@code FAILURE} without a reason code. No password value is ever written.</p>
     */
    public void changePassword(PasswordChangeRequest request, AuthenticatedUser currentUser,
                               String sourceIp, String userAgent) {
        if (request == null || request.oldPassword() == null || request.newPassword() == null) {
            auditPasswordChange(currentUser, AuditActions.FAILURE, null, sourceIp, userAgent);
            throw ApiException.badRequest(INVALID_BODY_MESSAGE);
        }
        User user = userMapper.findById(currentUser.id());
        if (user == null) {
            auditPasswordChange(currentUser, AuditActions.FAILURE, AuditActions.SESSION_EXPIRED,
                    sourceIp, userAgent);
            throw ApiException.unauthenticated();
        }
        if (!passwordEncoder.matches(request.oldPassword(), user.getPasswordHash())) {
            auditPasswordChange(currentUser, AuditActions.FAILURE, AuditActions.BAD_OLD_PASSWORD,
                    sourceIp, userAgent);
            throw ApiException.badRequest(BAD_OLD_PASSWORD_MESSAGE);
        }
        try {
            validatePassword(request.newPassword());
        } catch (ApiException invalidPassword) {
            auditPasswordChange(currentUser, AuditActions.FAILURE, null, sourceIp, userAgent);
            throw invalidPassword;
        }
        userMapper.updatePasswordHash(user.getId(), passwordEncoder.encode(request.newPassword()));
        // R-1: advance the credential generation only AFTER the new hash is
        // stored. Any login that verified the old hash before this point can
        // no longer register a session during signIn.
        sessionEpochRegistry.bumpEpoch(user.getUsername());
        auditPasswordChange(currentUser, AuditActions.SUCCESS, null, sourceIp, userAgent);
    }

    /**
     * Compatibility overload for callers that do not have a request context
     * (the P4-1-fix epoch test calls the service directly). IP/UA fall back to
     * the audit defaults; the password-change decision is unchanged.
     */
    public void changePassword(PasswordChangeRequest request, AuthenticatedUser currentUser) {
        changePassword(request, currentUser, null, null);
    }

    /** Records the logout event before the controller invalidates the session. */
    public void logout(AuthenticatedUser currentUser, String sourceIp, String userAgent) {
        auditService.record(
                currentUser.id(),
                auditActorName(currentUser.username()),
                AuditActions.LOGOUT,
                AuditActions.SESSION,
                null,
                AuditActions.SUCCESS,
                safeSourceIp(sourceIp),
                safeUserAgent(userAgent),
                null);
    }

    public SessionUserView currentUserView(AuthenticatedUser user) {
        return new SessionUserView(user.username(), user.role());
    }

    private static String normalizeUsername(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private static String truncate(String username) {
        return username.length() > MAX_USERNAME_LENGTH
                ? username.substring(0, MAX_USERNAME_LENGTH)
                : username;
    }

    static void validateUsername(String username) {
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw ApiException.badRequest(USERNAME_FORMAT_MESSAGE);
        }
    }

    /** 8-72 UTF-8 bytes, at least one ASCII letter and one digit, no controls. */
    static void validatePassword(String password) {
        if (password == null) {
            throw ApiException.badRequest(PASSWORD_FORMAT_MESSAGE);
        }
        int bytes = password.getBytes(StandardCharsets.UTF_8).length;
        if (bytes < 8 || bytes > 72) {
            throw ApiException.badRequest(PASSWORD_FORMAT_MESSAGE);
        }
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (int i = 0; i < password.length(); i++) {
            char character = password.charAt(i);
            if (Character.isISOControl(character)) {
                throw ApiException.badRequest(PASSWORD_FORMAT_MESSAGE);
            }
            if ((character >= 'A' && character <= 'Z') || (character >= 'a' && character <= 'z')) {
                hasLetter = true;
            } else if (character >= '0' && character <= '9') {
                hasDigit = true;
            }
        }
        if (!hasLetter || !hasDigit) {
            throw ApiException.badRequest(PASSWORD_FORMAT_MESSAGE);
        }
    }

    private Object lockFor(String key) {
        return loginLocks[Math.floorMod(key.hashCode(), loginLocks.length)];
    }

    private void auditSuccess(Long actorId, String actorName, String sourceIp, String userAgent) {
        auditService.record(actorId, auditActorName(actorName), AuditActions.LOGIN_SUCCESS,
                AuditActions.SESSION, null, AuditActions.SUCCESS,
                safeSourceIp(sourceIp), safeUserAgent(userAgent), null);
    }

    private void auditFailure(Long actorId, String actorName, String sourceIp, String userAgent,
                              String reasonCode) {
        auditService.record(actorId, actorName, AuditActions.LOGIN_FAILURE,
                AuditActions.SESSION, null, AuditActions.FAILURE,
                safeSourceIp(sourceIp), safeUserAgent(userAgent), reasonCode);
    }

    private void auditLocked(Long actorId, String actorName, String sourceIp, String userAgent) {
        auditService.record(actorId, actorName, AuditActions.LOGIN_LOCKED,
                AuditActions.SESSION, null, AuditActions.DENIED,
                safeSourceIp(sourceIp), safeUserAgent(userAgent), AuditActions.LOCKED);
    }

    /** Password change event; the resource is the account, never the password value. */
    private void auditPasswordChange(AuthenticatedUser actor, String result, String reasonCode,
                                     String sourceIp, String userAgent) {
        auditService.record(
                actor.id(),
                auditActorName(actor.username()),
                AuditActions.PASSWORD_CHANGE,
                AuditActions.USER,
                String.valueOf(actor.id()),
                result,
                safeSourceIp(sourceIp),
                safeUserAgent(userAgent),
                reasonCode);
    }

    /** Lowercase, CR/LF stripped, truncated to the column width, never empty. */
    static String auditActorName(String rawUsername) {
        if (rawUsername == null) {
            return "unknown";
        }
        String value = rawUsername.toLowerCase(Locale.ROOT)
                .replace("\r", "")
                .replace("\n", "");
        if (value.length() > MAX_USERNAME_LENGTH) {
            value = value.substring(0, MAX_USERNAME_LENGTH);
        }
        return value.isEmpty() ? "unknown" : value;
    }

    static String safeSourceIp(String sourceIp) {
        if (sourceIp == null || sourceIp.isBlank()) {
            return "unknown";
        }
        String value = sourceIp.replace("\r", "").replace("\n", "");
        return value.length() > 45 ? value.substring(0, 45) : value;
    }

    static String safeUserAgent(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return null;
        }
        String value = userAgent.replace("\r", "").replace("\n", "");
        return value.length() > 255 ? value.substring(0, 255) : value;
    }
}
