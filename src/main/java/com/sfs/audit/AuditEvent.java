package com.sfs.audit;

/**
 * One audit row, already limited to the 10-spec §5.2 columns. Callers must not
 * put passwords, hashes, tokens, file names, paths or request bodies in any
 * field.
 */
public record AuditEvent(
        Long actorId,
        String actorName,
        String action,
        String resourceType,
        String resourceId,
        String result,
        String sourceIp,
        String userAgent,
        String reasonCode) {
}
