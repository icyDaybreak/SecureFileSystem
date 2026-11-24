package com.sfs.audit;

/**
 * Audit sink. P4-① implements only the login events; P4-⑤ broadens the writer
 * and adds masking/query.
 */
public interface AuditWriter {

    /** Writes one row. Implementations must be best-effort and must not leak. */
    void write(AuditEvent event);
}
