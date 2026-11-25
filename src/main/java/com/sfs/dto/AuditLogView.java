package com.sfs.dto;

import com.sfs.audit.AuditLogEntry;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * One item of {@code GET /api/admin/audit-logs} (10-spec §3.8.3).
 *
 * <p>The field set is exact: {@code id, actor, action, resourceType,
 * resourceId, result, sourceIp, userAgent, reasonCode, createdAt}. {@code actor}
 * is the stored {@code actor_name}; the internal {@code actor_id} and every
 * credential/storage column stay out of the response.</p>
 */
public record AuditLogView(
        long id,
        String actor,
        String action,
        String resourceType,
        String resourceId,
        String result,
        String sourceIp,
        String userAgent,
        String reasonCode,
        String createdAt) {

    private static final DateTimeFormatter ISO_MILLIS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX");

    public static AuditLogView from(AuditLogEntry entry) {
        return new AuditLogView(
                entry.getId(),
                entry.getActorName(),
                entry.getAction(),
                entry.getResourceType(),
                entry.getResourceId(),
                entry.getResult(),
                entry.getSourceIp(),
                entry.getUserAgent(),
                entry.getReasonCode(),
                entry.getCreatedAt() == null
                        ? null
                        : entry.getCreatedAt()
                                .atZone(ZoneId.systemDefault())
                                .toOffsetDateTime()
                                .format(ISO_MILLIS));
    }
}
