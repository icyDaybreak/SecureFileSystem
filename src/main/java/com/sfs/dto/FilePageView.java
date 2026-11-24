package com.sfs.dto;

import java.util.List;

/**
 * 200 body of {@code GET /api/files} (10-spec §3.6.3).
 *
 * <p>P4-① only needs the authenticated empty page so that the auth acceptance
 * tests can assert the login hand-off. P4-② replaces the item type with the
 * real {@code FileMetadata}.</p>
 */
public record FilePageView(List<?> items, int page, int size, long total, int totalPages) {
}
