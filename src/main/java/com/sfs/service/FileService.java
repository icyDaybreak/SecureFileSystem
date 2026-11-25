package com.sfs.service;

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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;

/**
 * File upload/list/detail/download/delete (10-spec §3.6) and the resource-level
 * authorization boundary of §3.3/§3.9.
 *
 * <p>Authorization is decided here (skill red line 5): the controller never
 * trusts a client-supplied owner. Owner, effective VIEW/DOWNLOAD grants and the
 * ADMIN boundary are evaluated on every request; nothing is cached, so a
 * revoked or expired grant is denied on the very next access.</p>
 */
@Service
public class FileService {

    /** 10-spec §3.6.2: 1..10,485,760 bytes. */
    public static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    public static final int PAGE_SIZE = 20;

    private static final String PERMISSION_DOWNLOAD = "DOWNLOAD";
    private static final String ROLE_ADMIN = "ADMIN";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final FileMapper fileMapper;
    private final PermissionMapper permissionMapper;
    private final DeletedFileRegistry deletedFileRegistry;
    private final StorageService storageService;
    private final SafeFileName safeFileName;
    private final ContentTypeDetector contentTypeDetector;

    public FileService(FileMapper fileMapper,
                       PermissionMapper permissionMapper,
                       DeletedFileRegistry deletedFileRegistry,
                       StorageService storageService,
                       SafeFileName safeFileName,
                       ContentTypeDetector contentTypeDetector) {
        this.fileMapper = fileMapper;
        this.permissionMapper = permissionMapper;
        this.deletedFileRegistry = deletedFileRegistry;
        this.storageService = storageService;
        this.safeFileName = safeFileName;
        this.contentTypeDetector = contentTypeDetector;
    }

    /**
     * Validates name, content and size before any object or row is created
     * (10-spec §3.6.2). A failed validation therefore leaves the storage
     * directory byte-for-byte unchanged.
     */
    @Transactional
    public FileMetadata upload(AuthenticatedUser owner, MultipartFile upload) {
        String originalName = safeFileName.validate(upload.getOriginalFilename());

        byte[] content;
        try {
            content = upload.getBytes();
        } catch (IOException unreadable) {
            throw ApiException.internalError();
        }
        if (content.length == 0) {
            throw ApiException.badRequest("文件内容为空");
        }
        ContentTypeDetector.DetectedType type = contentTypeDetector.detect(originalName, content);
        if (content.length > MAX_FILE_SIZE) {
            throw ApiException.payloadTooLarge();
        }

        String storageKey = storageService.newStorageKey();
        byte[] nonce = new byte[12];
        RANDOM.nextBytes(nonce);

        storageService.write(storageKey, content);
        try {
            FileRecord record = new FileRecord();
            record.setOwnerId(owner.id());
            record.setOriginalName(originalName);
            record.setStorageKey(storageKey);
            record.setSizeBytes(content.length);
            record.setMimeType(type.mimeType());
            record.setSha256(sha256Hex(content));
            record.setNonce(nonce);
            if (fileMapper.insert(record) != 1 || record.getId() == null) {
                throw ApiException.internalError();
            }
            FileRecord stored = fileMapper.findById(record.getId());
            return FileMetadata.from(stored);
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
        return FileMetadata.from(readable(user, id, false));
    }

    public FileDownload download(AuthenticatedUser user, long id) {
        FileRecord record = readable(user, id, true);
        byte[] content = storageService.read(record.getStorageKey());
        return new FileDownload(FileMetadata.from(record), content);
    }

    @Transactional
    public void delete(AuthenticatedUser owner, long id) {
        FileRecord record = mustFindForUser(owner, id);
        if (!record.getOwnerId().equals(owner.id())) {
            // ADMIN is not an exception: 10-spec §3.9 keeps delete owner-only.
            throw ApiException.fileForbidden();
        }
        if (fileMapper.deleteByIdAndOwner(id, owner.id()) != 1) {
            throw ApiException.notFound();
        }
        // Metadata is gone first, so a failed object delete cannot leave a
        // downloadable row behind; the orphan object is reported by the log.
        storageService.delete(record.getStorageKey());
        // §3.3: the owner's next access to this id must be 404, not 403.
        deletedFileRegistry.record(id, owner.id());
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

    private static String sha256Hex(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by the JRE", impossible);
        }
    }
}
