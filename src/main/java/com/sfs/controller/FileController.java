package com.sfs.controller;

import com.sfs.dto.ApiException;
import com.sfs.dto.FileDownload;
import com.sfs.dto.FileMetadata;
import com.sfs.dto.FilePageView;
import com.sfs.security.AuthenticatedUser;
import com.sfs.security.SessionAuthManager;
import com.sfs.service.FileService;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * File REST endpoints (10-spec §3.6).
 *
 * <p>Bind/parse only: authentication is enforced by the filter chain, object
 * authorization by {@link FileService}, and every response uses a DTO that
 * cannot carry a storage key, hash, nonce or absolute path.</p>
 */
@RestController
public class FileController {

    private static final String PAGE_ERROR = "分页参数不合法";
    private static final int MAX_QUERY_LENGTH = 100;

    private final FileService fileService;
    private final SessionAuthManager sessionAuthManager;

    public FileController(FileService fileService, SessionAuthManager sessionAuthManager) {
        this.fileService = fileService;
        this.sessionAuthManager = sessionAuthManager;
    }

    @PostMapping(value = "/api/files", produces = "application/json;charset=UTF-8")
    public ResponseEntity<FileMetadata> upload(@RequestParam("file") MultipartFile file) {
        AuthenticatedUser currentUser = sessionAuthManager.requireCurrentUser();
        FileMetadata metadata = fileService.upload(currentUser, file);
        return ResponseEntity.created(URI.create("/api/files/" + metadata.id())).body(metadata);
    }

    @GetMapping(value = "/api/files", produces = "application/json;charset=UTF-8")
    public FilePageView list(@RequestParam(required = false) String page,
                             @RequestParam(required = false) String size,
                             @RequestParam(required = false) String q) {
        AuthenticatedUser currentUser = sessionAuthManager.requireCurrentUser();
        return fileService.list(currentUser, parsePage(page), parseSize(size), parseQuery(q));
    }

    @GetMapping(value = "/api/files/{id}", produces = "application/json;charset=UTF-8")
    public FileMetadata detail(@PathVariable long id) {
        return fileService.detail(sessionAuthManager.requireCurrentUser(), id);
    }

    @GetMapping("/api/files/{id}/content")
    public ResponseEntity<byte[]> content(@PathVariable long id) {
        FileDownload download = fileService.download(sessionAuthManager.requireCurrentUser(), id);
        FileMetadata metadata = download.metadata();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(metadata.mimeType()))
                .contentLength(download.content().length)
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition(metadata.originalName()))
                .cacheControl(CacheControl.noStore())
                .body(download.content());
    }

    @DeleteMapping("/api/files/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        fileService.delete(sessionAuthManager.requireCurrentUser(), id);
        return ResponseEntity.noContent().build();
    }

    private static String contentDisposition(String originalName) {
        return ContentDisposition.attachment()
                .filename(originalName, StandardCharsets.UTF_8)
                .build()
                .toString();
    }

    private static int parsePage(String page) {
        if (page == null || page.isEmpty()) {
            return 0;
        }
        try {
            int value = Integer.parseInt(page);
            if (value < 0) {
                throw ApiException.badRequest(PAGE_ERROR);
            }
            return value;
        } catch (NumberFormatException invalid) {
            throw ApiException.badRequest(PAGE_ERROR);
        }
    }

    private static int parseSize(String size) {
        if (size == null || size.isEmpty()) {
            return FileService.PAGE_SIZE;
        }
        try {
            if (Integer.parseInt(size) != FileService.PAGE_SIZE) {
                throw ApiException.badRequest(PAGE_ERROR);
            }
            return FileService.PAGE_SIZE;
        } catch (NumberFormatException invalid) {
            throw ApiException.badRequest(PAGE_ERROR);
        }
    }

    private static String parseQuery(String q) {
        if (q == null || q.isEmpty()) {
            return null;
        }
        if (q.length() > MAX_QUERY_LENGTH) {
            throw ApiException.badRequest(PAGE_ERROR);
        }
        return q;
    }
}
