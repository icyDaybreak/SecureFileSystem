package com.sfs.audit;

import java.util.Set;

/**
 * Closed vocabularies for {@code audit_logs} (10-spec §5.1, §5.5).
 *
 * <p>Every value here already exists in {@code db/V1__create_core_tables.sql}
 * ({@code action} / {@code resource_type} / {@code result} ENUMs) or in the
 * §5.5 {@code reason_code} whitelist. Nothing is invented at a call site; the
 * enum check is repeated in {@code AuditService} so an invalid literal can
 * never turn an audit row into a database error that would be retried or
 * leaked.</p>
 */
public final class AuditActions {

    // ---- action (V1 audit_logs.action ENUM, in DDL order) ----
    public static final String LOGIN_SUCCESS = "LOGIN_SUCCESS";
    public static final String LOGIN_FAILURE = "LOGIN_FAILURE";
    public static final String LOGIN_LOCKED = "LOGIN_LOCKED";
    public static final String LOGOUT = "LOGOUT";
    public static final String PASSWORD_CHANGE = "PASSWORD_CHANGE";
    public static final String USER_STATUS_CHANGE = "USER_STATUS_CHANGE";
    public static final String FILE_UPLOAD = "FILE_UPLOAD";
    public static final String FILE_DOWNLOAD = "FILE_DOWNLOAD";
    public static final String FILE_DELETE = "FILE_DELETE";
    public static final String PERMISSION_GRANT = "PERMISSION_GRANT";
    public static final String PERMISSION_REVOKE = "PERMISSION_REVOKE";
    public static final String ACCESS_DENIED = "ACCESS_DENIED";
    public static final String INTEGRITY_FAILURE = "INTEGRITY_FAILURE";
    public static final String AUDIT_QUERY = "AUDIT_QUERY";

    // ---- resource_type ----
    public static final String USER = "USER";
    public static final String FILE = "FILE";
    public static final String PERMISSION = "PERMISSION";
    public static final String AUDIT_LOG = "AUDIT_LOG";
    public static final String SESSION = "SESSION";

    // ---- result ----
    public static final String SUCCESS = "SUCCESS";
    public static final String FAILURE = "FAILURE";
    public static final String DENIED = "DENIED";

    // ---- reason_code (10-spec §5.5 whitelist) ----
    public static final String BAD_CREDENTIALS = "BAD_CREDENTIALS";
    public static final String LOCKED = "LOCKED";
    public static final String BAD_OLD_PASSWORD = "BAD_OLD_PASSWORD";
    public static final String ACCOUNT_DISABLED = "ACCOUNT_DISABLED";
    public static final String NOT_OWNER = "NOT_OWNER";
    public static final String NO_GRANT = "NO_GRANT";
    public static final String GRANT_EXPIRED = "GRANT_EXPIRED";
    public static final String GRANT_REVOKED = "GRANT_REVOKED";
    public static final String ROLE_DENIED = "ROLE_DENIED";
    public static final String CSRF = "CSRF";
    public static final String OVERSIZE = "OVERSIZE";
    public static final String BAD_TYPE = "BAD_TYPE";
    public static final String BAD_NAME = "BAD_NAME";
    public static final String BAD_GRANTEE = "BAD_GRANTEE";
    public static final String TAMPERED = "TAMPERED";
    public static final String DIGEST_MISMATCH = "DIGEST_MISMATCH";
    public static final String NONCE_MISMATCH = "NONCE_MISMATCH";
    public static final String OBJECT_MISSING = "OBJECT_MISSING";
    public static final String SESSION_EXPIRED = "SESSION_EXPIRED";

    private static final Set<String> ACTIONS = Set.of(
            LOGIN_SUCCESS, LOGIN_FAILURE, LOGIN_LOCKED, LOGOUT,
            PASSWORD_CHANGE, USER_STATUS_CHANGE, FILE_UPLOAD,
            FILE_DOWNLOAD, FILE_DELETE, PERMISSION_GRANT,
            PERMISSION_REVOKE, ACCESS_DENIED, INTEGRITY_FAILURE,
            AUDIT_QUERY);

    private static final Set<String> RESOURCE_TYPES =
            Set.of(USER, FILE, PERMISSION, AUDIT_LOG, SESSION);

    private static final Set<String> RESULTS = Set.of(SUCCESS, FAILURE, DENIED);

    private static final Set<String> REASON_CODES = Set.of(
            BAD_CREDENTIALS, LOCKED, BAD_OLD_PASSWORD, ACCOUNT_DISABLED,
            NOT_OWNER, NO_GRANT, GRANT_EXPIRED, GRANT_REVOKED, ROLE_DENIED,
            CSRF, OVERSIZE, BAD_TYPE, BAD_NAME, BAD_GRANTEE, TAMPERED,
            DIGEST_MISMATCH, NONCE_MISMATCH, OBJECT_MISSING, SESSION_EXPIRED);

    private AuditActions() {
    }

    public static boolean isAction(String value) {
        return value != null && ACTIONS.contains(value);
    }

    public static boolean isResourceType(String value) {
        return value != null && RESOURCE_TYPES.contains(value);
    }

    public static boolean isResult(String value) {
        return value != null && RESULTS.contains(value);
    }

    public static boolean isReasonCode(String value) {
        return value != null && REASON_CODES.contains(value);
    }
}
