package com.sfs.dto;

import com.sfs.entity.FileRecord;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * The exact 6-field metadata body of 10-spec §3.6.1. Nothing else may be
 * serialized: no storageKey, sha256, nonce, path or absolutePath (R-15).
 */
public record FileMetadata(
        long id,
        String originalName,
        long size,
        String mimeType,
        String uploadedAt,
        String owner) {

    private static final DateTimeFormatter ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    public static FileMetadata from(FileRecord record) {
        String uploadedAt = record.getCreatedAt() == null
                ? null
                : record.getCreatedAt()
                        .atZone(ZoneId.systemDefault())
                        .toOffsetDateTime()
                        .format(ISO_OFFSET);
        return new FileMetadata(
                record.getId(),
                record.getOriginalName(),
                record.getSizeBytes(),
                record.getMimeType(),
                uploadedAt,
                record.getOwnerUsername());
    }
}
