package com.sfs.dto;

import java.util.List;

/**
 * 200 body of {@code GET /api/files} (10-spec §3.6.3).
 *
 * <p>{@code page} is zero-based, {@code size} is fixed at 20 and
 * {@code totalPages} rounds up from {@code total}.</p>
 */
public record FilePageView(List<FileMetadata> items, int page, int size, long total, int totalPages) {
}
