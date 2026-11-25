package com.sfs.audit;

/**
 * Audit sink. P4-⑤ routes the business events (file/permission/query) through
 * {@code AuditService} and keeps the login events in {@code AuthService}; both
 * paths write the same §5.2 columns and accept only the §5.1/§5.5 vocabulary.
 */
public interface AuditWriter {

    /** Writes one row. Implementations must be best-effort and must not leak. */
    void write(AuditEvent event);
}
