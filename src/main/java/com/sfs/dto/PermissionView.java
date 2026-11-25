package com.sfs.dto;

import com.sfs.entity.FilePermission;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Response body of {@code POST /api/files/{id}/permissions} (10-spec §3.7.1).
 *
 * <p>Only the fields the spec lists: {@code id, fileId, grantee, permission,
 * expiresAt, revokedAt}. It carries no receiver hash, session or storage data.
 * Timestamps are rendered with millisecond precision and an offset.</p>
 */
public record PermissionView(long id, long fileId, String grantee, String permission,
                             String expiresAt, String revokedAt) {

    private static final DateTimeFormatter ISO_MILLIS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX");

    public static PermissionView from(FilePermission permission, String grantee) {
        return new PermissionView(
                permission.getId(),
                permission.getFileId(),
                grantee,
                permission.getPermission(),
                format(permission.getExpiresAt()),
                format(permission.getRevokedAt()));
    }

    private static String format(LocalDateTime value) {
        if (value == null) {
            return null;
        }
        return value.atZone(ZoneId.systemDefault()).toOffsetDateTime().format(ISO_MILLIS);
    }
}
