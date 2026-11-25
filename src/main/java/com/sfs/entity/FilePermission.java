package com.sfs.entity;

import java.time.LocalDateTime;

/**
 * Row of the {@code file_permissions} table (10-spec §2.3.3).
 *
 * <p>One row per {@code (file_id, grantee_id)}. Re-granting updates the same
 * row and clears {@code revoked_at}; revoking only sets {@code revoked_at}
 * (history is kept). The active check is
 * {@code revoked_at IS NULL AND (expires_at IS NULL OR expires_at > now)}.</p>
 */
public class FilePermission {

    private Long id;
    private Long fileId;
    private Long granteeId;
    private Long grantedBy;
    private String permission;
    private LocalDateTime expiresAt;
    private LocalDateTime revokedAt;
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getFileId() {
        return fileId;
    }

    public void setFileId(Long fileId) {
        this.fileId = fileId;
    }

    public Long getGranteeId() {
        return granteeId;
    }

    public void setGranteeId(Long granteeId) {
        this.granteeId = granteeId;
    }

    public Long getGrantedBy() {
        return grantedBy;
    }

    public void setGrantedBy(Long grantedBy) {
        this.grantedBy = grantedBy;
    }

    public String getPermission() {
        return permission;
    }

    public void setPermission(String permission) {
        this.permission = permission;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public LocalDateTime getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(LocalDateTime revokedAt) {
        this.revokedAt = revokedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
