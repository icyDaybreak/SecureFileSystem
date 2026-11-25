package com.sfs.entity;

import java.time.LocalDateTime;

/**
 * Row of the {@code files} table (10-spec §2.2).
 *
 * <p>Mutable POJO for MyBatis. {@code storageKey}, {@code sha256} and
 * {@code nonce} stay inside the server; the REST layer must map this entity to
 * {@code FileMetadata} and never serialize it directly (R-15, skill red line 2).
 * {@code ownerUsername} is filled only by the join used for list/detail.</p>
 */
public class FileRecord {

    private Long id;
    private Long ownerId;
    private String ownerUsername;
    private String originalName;
    private String storageKey;
    private long sizeBytes;
    private String mimeType;
    private String sha256;
    private byte[] nonce;
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(Long ownerId) {
        this.ownerId = ownerId;
    }

    public String getOwnerUsername() {
        return ownerUsername;
    }

    public void setOwnerUsername(String ownerUsername) {
        this.ownerUsername = ownerUsername;
    }

    public String getOriginalName() {
        return originalName;
    }

    public void setOriginalName(String originalName) {
        this.originalName = originalName;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public String getMimeType() {
        return mimeType;
    }

    public void setMimeType(String mimeType) {
        this.mimeType = mimeType;
    }

    public String getSha256() {
        return sha256;
    }

    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    public byte[] getNonce() {
        return nonce;
    }

    public void setNonce(byte[] nonce) {
        this.nonce = nonce;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
