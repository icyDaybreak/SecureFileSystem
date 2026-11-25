package com.sfs.service;

import com.sfs.dto.ApiException;
import com.sfs.dto.FileDownload;
import com.sfs.dto.FileMetadata;
import com.sfs.dto.FilePageView;
import com.sfs.entity.FileRecord;
import com.sfs.mapper.FileMapper;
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
import java.util.HexFormat;
import java.util.List;

/**
 * File upload/list/detail/download/delete (10-spec §3.6).
 *
 * <p>Authorization is decided here (skill red line 5): the controller never
 * trusts a client-supplied owner. P4-② grants no cross-user access yet; P4-③
 * extends {@link #requireOwner} with VIEW/DOWNLOAD grants. The transitional
 * missing-id answer is 404 so that "owner deleted his own file" is correct;
 * P4-③ reconciles it with the unified 403 rule of §3.3.</p>
 */
@Service
public class FileService {

    /** 10-spec §3.6.2: 1..10,485,760 bytes. */
    public static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    public static final int PAGE_SIZE = 20;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final FileMapper fileMapper;
    private final StorageService storageService;
    private final SafeFileName safeFileName;
    private final ContentTypeDetector contentTypeDetector;

    public FileService(FileMapper fileMapper,
                       StorageService storageService,
                       SafeFileName safeFileName,
                       ContentTypeDetector contentTypeDetector) {
        this.fileMapper = fileMapper;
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

    public FilePageView list(AuthenticatedUser owner, int page, int size, String q) {
        long total = fileMapper.countByOwner(owner.id(), q);
        long offset = (long) page * size;
        List<FileMetadata> items = fileMapper
                .findPageByOwner(owner.id(), q, size, offset)
                .stream()
                .map(FileMetadata::from)
                .toList();
        int totalPages = total == 0 ? 0 : (int) ((total + size - 1) / size);
        return new FilePageView(items, page, size, total, totalPages);
    }

    public FileMetadata detail(AuthenticatedUser user, long id) {
        return FileMetadata.from(requireOwner(user, id));
    }

    public FileDownload download(AuthenticatedUser user, long id) {
        FileRecord record = requireOwner(user, id);
        byte[] content = storageService.read(record.getStorageKey());
        return new FileDownload(FileMetadata.from(record), content);
    }

    @Transactional
    public void delete(AuthenticatedUser owner, long id) {
        FileRecord record = requireOwner(owner, id);
        if (fileMapper.deleteByIdAndOwner(id, owner.id()) != 1) {
            throw ApiException.notFound();
        }
        // Metadata is gone first, so a failed object delete cannot leave a
        // downloadable row behind; the orphan object is reported by the log.
        storageService.delete(record.getStorageKey());
    }

    private FileRecord requireOwner(AuthenticatedUser user, long id) {
        FileRecord record = fileMapper.findById(id);
        if (record == null) {
            throw ApiException.notFound();
        }
        if (!record.getOwnerId().equals(user.id())) {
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
