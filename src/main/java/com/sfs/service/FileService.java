package com.sfs.service;

import com.sfs.audit.AuditActions;
import com.sfs.crypto.NonceMismatchException;
import com.sfs.crypto.Sha256;
import com.sfs.dto.ApiException;
import com.sfs.dto.FileDownload;
import com.sfs.dto.FileMetadata;
import com.sfs.dto.FilePageView;
import com.sfs.entity.FilePermission;
import com.sfs.entity.FileRecord;
import com.sfs.mapper.FileMapper;
import com.sfs.mapper.PermissionMapper;
import com.sfs.security.AuthenticatedUser;
import com.sfs.storage.ContentTypeDetector;
import com.sfs.storage.SafeFileName;
import com.sfs.storage.StorageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * File upload/list/detail/download/delete (10-spec §3.6) and the resource-level
 * authorization boundary of §3.3/§3.9.
 *
 * <p>Authorization is decided here (skill red line 5): the controller never
 * trusts a client-supplied owner. Owner, effective VIEW/DOWNLOAD grants and the
 * ADMIN boundary are evaluated on every request; nothing is cached, so a
 * revoked or expired grant is denied on the very next access.</p>
 *
 * <p>Audit (P4-⑤): success and denial paths both write one §5.1 event. The
 * event carries ids/enums only — never the original file name, storage key,
 * hash, path or any byte of the file. Writes go through {@link AuditService}
 * with {@code REQUIRES_NEW}, so a 403/409 that rolls back the business
 * transaction still leaves its audit row behind.</p>
 */
@Service
public class FileService {

    /** 10-spec §3.6.2: 1..10,485,760 bytes. */
    public static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    public static final int PAGE_SIZE = 20;

    private static final String PERMISSION_DOWNLOAD = "DOWNLOAD";
    private static final String ROLE_ADMIN = "ADMIN";

    private final FileMapper fileMapper;
    private final PermissionMapper permissionMapper;
    private final DeletedFileRegistry deletedFileRegistry;
    private final StorageService storageService;
    private final SafeFileName safeFileName;
    private final ContentTypeDetector contentTypeDetector;
    private final AuditService auditService;

    public FileService(FileMapper fileMapper,
                       PermissionMapper permissionMapper,
                       DeletedFileRegistry deletedFileRegistry,
                       StorageService storageService,
                       SafeFileName safeFileName,
                       ContentTypeDetector contentTypeDetector,
                       AuditService auditService) {
        this.fileMapper = fileMapper;
        this.permissionMapper = permissionMapper;
        this.deletedFileRegistry = deletedFileRegistry;
        this.storageService = storageService;
        this.safeFileName = safeFileName;
        this.contentTypeDetector = contentTypeDetector;
        this.auditService = auditService;
    }

    /**
     * Validates name, content and size before any object or row is created
     * (10-spec §3.6.2). A failed validation therefore leaves the storage
     * directory byte-for-byte unchanged. Each rejection is audited with the
     * §5.1/{@code reason_code} vocabulary: {@code BAD_NAME}, {@code BAD_TYPE},
     * {@code OVERSIZE}.
     */
    @Transactional
    public FileMetadata upload(AuthenticatedUser owner, MultipartFile upload) {
        String originalName;
        try {
            originalName = safeFileName.validate(upload.getOriginalFilename());
        } catch (ApiException invalidName) {
            auditDenied(owner, AuditActions.FILE_UPLOAD, null, AuditActions.BAD_NAME);
            throw invalidName;
        }

        byte[] content;
        try {
            content = upload.getBytes();
        } catch (IOException unreadable) {
            throw ApiException.internalError();
        }
        if (content.length == 0) {
            // "文件内容为空" has no reason_code in the §5.5 whitelist; the
            // action/result pair still records the rejection.
            auditDenied(owner, AuditActions.FILE_UPLOAD, null, null);
            throw ApiException.badRequest("文件内容为空");
        }
        ContentTypeDetector.DetectedType type;
        try {
            type = contentTypeDetector.detect(originalName, content);
        } catch (ApiException invalidType) {
            auditDenied(owner, AuditActions.FILE_UPLOAD, null, AuditActions.BAD_TYPE);
            throw invalidType;
        }
        if (content.length > MAX_FILE_SIZE) {
            auditDenied(owner, AuditActions.FILE_UPLOAD, null, AuditActions.OVERSIZE);
            throw ApiException.payloadTooLarge();
        }

        String storageKey = storageService.newStorageKey();
        String digest = Sha256.hex(content);

        // Encrypt before the first byte reaches disk; the returned nonce is
        // the same 12 bytes stored in the object header (10-spec §4.5).
        byte[] nonce = storageService.write(storageKey, content);
        try {
            FileRecord record = new FileRecord();
            record.setOwnerId(owner.id());
            record.setOriginalName(originalName);
            record.setStorageKey(storageKey);
            record.setSizeBytes(content.length);
            record.setMimeType(type.mimeType());
            record.setSha256(digest);
            record.setNonce(nonce);
            if (fileMapper.insert(record) != 1 || record.getId() == null) {
                throw ApiException.internalError();
            }
            FileRecord stored = fileMapper.findById(record.getId());
            FileMetadata metadata = FileMetadata.from(stored);
            auditSuccess(owner, AuditActions.FILE_UPLOAD, metadata.id());
            return metadata;
        } catch (RuntimeException failure) {
            // 10-spec §3.6.2 step 8: a failed insert must not leave an orphan object.
            storageService.delete(storageKey);
            throw failure;
        }
    }

    public FilePageView list(AuthenticatedUser user, int page, int size, String q) {
        LocalDateTime now = LocalDateTime.now();
        long total = fileMapper.countVisibleTo(user.id(), now, q);
        long offset = (long) page * size;
        List<FileMetadata> items = fileMapper
                .findPageVisibleTo(user.id(), now, q, size, offset)
                .stream()
                .map(FileMetadata::from)
                .toList();
        int totalPages = total == 0 ? 0 : (int) ((total + size - 1) / size);
        return new FilePageView(items, page, size, total, totalPages);
    }

    public FileMetadata detail(AuthenticatedUser user, long id) {
        try {
            return FileMetadata.from(readable(user, id, false));
        } catch (ApiException denied) {
            auditReadDenied(user, id, denied);
            throw denied;
        }
    }

    public FileDownload download(AuthenticatedUser user, long id) {
        FileRecord record;
        try {
            record = readable(user, id, true);
        } catch (ApiException denied) {
            auditReadDenied(user, id, denied);
            throw denied;
        }

        // 10-spec §4.6: nonce check + GCM tag are enforced before any plaintext
        // is returned; the digest and length are checked afterwards. A missing
        // object is a server-side inconsistency (fixed 500), but it is still a
        // recorded integrity failure.
        if (!storageService.exists(record.getStorageKey())) {
            auditIntegrityFailure(user, id, AuditActions.OBJECT_MISSING);
            throw ApiException.internalError();
        }
        byte[] content;
        try {
            content = storageService.read(record.getStorageKey(), record.getNonce());
        } catch (NonceMismatchException mismatch) {
            // Same frozen 409 body, but the audit reason must distinguish a
            // header/DB nonce mismatch from a tag failure (10-spec §4.7).
            auditIntegrityFailure(user, id, AuditActions.NONCE_MISMATCH);
            throw ApiException.integrityFailure();
        } catch (ApiException failure) {
            if (failure.status() == 409) {
                // GCM tag/authentication failure (or another integrity fault)
                // surfaces as the same frozen 409 to the client.
                auditIntegrityFailure(user, id, AuditActions.TAMPERED);
            }
            throw failure;
        }
        if (content.length != record.getSizeBytes()) {
            auditIntegrityFailure(user, id, AuditActions.DIGEST_MISMATCH);
            throw ApiException.integrityFailure();
        }
        if (!Sha256.matches(content, record.getSha256())) {
            auditIntegrityFailure(user, id, AuditActions.DIGEST_MISMATCH);
            throw ApiException.integrityFailure();
        }
        auditSuccess(user, AuditActions.FILE_DOWNLOAD, id);
        return new FileDownload(FileMetadata.from(record), content);
    }

    @Transactional
    public void delete(AuthenticatedUser owner, long id) {
        FileRecord record;
        try {
            record = mustFindForUser(owner, id);
        } catch (ApiException missing) {
            auditDeleteRejected(owner, id, missing);
            throw missing;
        }
        if (!record.getOwnerId().equals(owner.id())) {
            // ADMIN is not an exception: 10-spec §3.9 keeps delete owner-only.
            auditDenied(owner, AuditActions.FILE_DELETE, Long.toString(id), AuditActions.NOT_OWNER);
            throw ApiException.fileForbidden();
        }
        if (fileMapper.deleteByIdAndOwner(id, owner.id()) != 1) {
            auditService.record(owner, AuditActions.FILE_DELETE, AuditActions.FILE,
                    Long.toString(id), AuditActions.FAILURE, AuditActions.OBJECT_MISSING);
            throw ApiException.notFound();
        }
        // Metadata is gone first, so a failed object delete cannot leave a
        // downloadable row behind; the orphan object is reported by the log.
        storageService.delete(record.getStorageKey());
        // §3.3: the owner's next access to this id must be 404, not 403.
        deletedFileRegistry.record(id, owner.id());
        auditSuccess(owner, AuditActions.FILE_DELETE, id);
    }

    /**
     * Owner, effective VIEW (detail) or effective DOWNLOAD (download).
     *
     * <p>ADMIN is deliberately not granted read access when it is not the owner
     * or a grantee (R-22); admins can manage permissions instead. Missing ids
     * answer 403 for everyone except the owner of a just-deleted file (404).</p>
     */
    private FileRecord readable(AuthenticatedUser user, long id, boolean download) {
        FileRecord record = mustFindForUser(user, id);
        if (record.getOwnerId().equals(user.id())) {
            return record;
        }
        if (ROLE_ADMIN.equals(user.role())) {
            throw ApiException.fileForbidden();
        }
        FilePermission permission = permissionMapper.findActive(id, user.id(), LocalDateTime.now());
        if (permission == null) {
            throw ApiException.fileForbidden();
        }
        if (download && !PERMISSION_DOWNLOAD.equals(permission.getPermission())) {
            throw ApiException.fileForbidden();
        }
        return record;
    }

    /**
     * §3.3 boundary: the same frozen 403 for "exists but forbidden" and
     * "missing"; only the owner of a just-deleted id gets 404 (tombstone).
     */
    private FileRecord mustFindForUser(AuthenticatedUser user, long id) {
        FileRecord record = fileMapper.findById(id);
        if (record == null) {
            if (deletedFileRegistry.ownerMatches(id, user.id())) {
                throw ApiException.notFound();
            }
            throw ApiException.fileForbidden();
        }
        return record;
    }

    private void auditSuccess(AuthenticatedUser actor, String action, long fileId) {
        auditService.record(actor, action, AuditActions.FILE,
                Long.toString(fileId), AuditActions.SUCCESS, null);
    }

    private void auditDenied(AuthenticatedUser actor, String action, String resourceId, String reason) {
        auditService.record(actor, action, AuditActions.FILE, resourceId, AuditActions.DENIED, reason);
    }

    /**
     * 403 vs 404: a missing id stays indistinguishable on the wire, but the
     * audit reason records whether the caller was an ADMIN (ROLE_DENIED) or
     * simply had no grant (NO_GRANT); a tombstoned id is OBJECT_MISSING.
     */
    private void auditReadDenied(AuthenticatedUser actor, long id, ApiException failure) {
        String reason;
        if (failure.status() == 404) {
            reason = AuditActions.OBJECT_MISSING;
        } else {
            reason = ROLE_ADMIN.equals(actor.role()) ? AuditActions.ROLE_DENIED : AuditActions.NO_GRANT;
        }
        auditService.record(actor, AuditActions.ACCESS_DENIED, AuditActions.FILE,
                Long.toString(id), AuditActions.DENIED, reason);
    }

    private void auditDeleteRejected(AuthenticatedUser actor, long id, ApiException failure) {
        String result = failure.status() == 404 ? AuditActions.FAILURE : AuditActions.DENIED;
        String reason = failure.status() == 404 ? AuditActions.OBJECT_MISSING : AuditActions.NOT_OWNER;
        auditService.record(actor, AuditActions.FILE_DELETE, AuditActions.FILE,
                Long.toString(id), result, reason);
    }

    private void auditIntegrityFailure(AuthenticatedUser actor, long id, String reason) {
        auditService.record(actor, AuditActions.INTEGRITY_FAILURE, AuditActions.FILE,
                Long.toString(id), AuditActions.FAILURE, reason);
    }
}
