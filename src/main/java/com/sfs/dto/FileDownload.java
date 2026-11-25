package com.sfs.dto;

/**
 * Server-side pair of metadata and plaintext bytes for
 * {@code GET /api/files/{id}/content}. Only the controller turns this into the
 * response; no path or key is part of it.
 */
public record FileDownload(FileMetadata metadata, byte[] content) {
}
