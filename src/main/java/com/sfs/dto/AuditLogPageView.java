package com.sfs.dto;

import java.util.List;

/**
 * Page body of {@code GET /api/admin/audit-logs} (10-spec §3.8.3): the same
 * {@code items,page,size,total,totalPages} envelope as the other list APIs.
 */
public record AuditLogPageView(
        List<AuditLogView> items,
        int page,
        int size,
        long total,
        int totalPages) {
}
