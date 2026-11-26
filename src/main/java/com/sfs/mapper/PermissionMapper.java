package com.sfs.mapper;

import com.sfs.entity.FilePermission;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * File-level permission persistence (10-spec §2.3.3, §3.7). Every statement is
 * in {@code src/main/resources/mapper/PermissionMapper.xml} and uses
 * {@code #{}} bind parameters only.
 */
@Mapper
public interface PermissionMapper {

    /**
     * The one row for {@code (file_id, grantee_id)}, revoked or not. Used by the
     * upsert path and to return the authoritative row after a write.
     */
    FilePermission findByFileAndGrantee(@Param("fileId") long fileId,
                                        @Param("granteeId") long granteeId);

    /**
     * The row only when it is currently effective:
     * {@code revoked_at IS NULL AND (expires_at IS NULL OR expires_at > now)}.
     */
    FilePermission findActive(@Param("fileId") long fileId,
                              @Param("granteeId") long granteeId,
                              @Param("now") LocalDateTime now);

    /**
     * P4-⑦ detail page: every currently effective grant of one file. Callers
     * must already be the owner or an ADMIN (enforced by the service); this
     * statement is read-only and ordered by id for a stable page.
     */
    List<FilePermission> findActiveByFile(@Param("fileId") long fileId,
                                          @Param("now") LocalDateTime now);

    /** Inserts the row and fills the generated id back into {@code permission.id}. */
    int insert(FilePermission permission);

    /**
     * Re-grant over the unique key: clears {@code revoked_at} and overwrites
     * {@code granted_by}, {@code permission} and {@code expires_at}.
     */
    int regrant(@Param("fileId") long fileId,
                @Param("granteeId") long granteeId,
                @Param("grantedBy") long grantedBy,
                @Param("permission") String permission,
                @Param("expiresAt") LocalDateTime expiresAt);

    /** Sets {@code revoked_at} only when the row is still active. */
    int revoke(@Param("fileId") long fileId,
               @Param("granteeId") long granteeId,
               @Param("revokedAt") LocalDateTime revokedAt);
}
