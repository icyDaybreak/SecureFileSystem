package com.sfs.service;

import com.sfs.audit.AuditActions;
import com.sfs.dto.ApiException;
import com.sfs.dto.GrantPermissionRequest;
import com.sfs.dto.PermissionView;
import com.sfs.entity.FilePermission;
import com.sfs.entity.FileRecord;
import com.sfs.entity.User;
import com.sfs.mapper.FileMapper;
import com.sfs.mapper.PermissionMapper;
import com.sfs.mapper.UserMapper;
import com.sfs.security.AuthenticatedUser;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

/**
 * Grant/revoke of file-level permissions (10-spec §3.7).
 *
 * <p>Authorization is decided here, never by the client:</p>
 * <ul>
 *   <li>only the owner or an ADMIN may grant/revoke;</li>
 *   <li>the receiver must exist and be ACTIVE, and must not be the caller;</li>
 *   <li>a grantee cannot re-grant; a non-owner cannot grant;</li>
 *   <li>the same receiver is an upsert on {@code (file_id, grantee_id)}:
 *       re-granting clears {@code revoked_at} and overwrites the type/expiry.</li>
 * </ul>
 *
 * <p>Revocation and expiry need no cache: every read calls
 * {@link PermissionMapper#findActive} with the current time, so the next
 * request after a revoke/expiry is already denied.</p>
 *
 * <p>Audit (P4-⑤): both success and denial write one §5.1 event. The
 * resource is the file id, so a row never needs the receiver's name, hash or
 * session; a re-grant attempt by a non-owner is {@code DENIED/NOT_OWNER}.</p>
 */
@Service
public class PermissionService {

    private static final String VIEW = "VIEW";
    private static final String DOWNLOAD = "DOWNLOAD";
    private static final String ROLE_ADMIN = "ADMIN";
    private static final String STATUS_ACTIVE = "ACTIVE";

    private static final String INVALID_BODY = "请求不合法";
    private static final String RECEIVER_INVALID = "接收者不存在或未启用";
    private static final String PERMISSION_INVALID = "权限类型不合法";
    private static final String EXPIRY_INVALID = "过期时间不合法";
    private static final String SELF_GRANT = "不能授权给自己";
    private static final String OWNER_RECEIVER = "不能授权给文件所有者";

    private static final DateTimeFormatter DISPLAY_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final PermissionMapper permissionMapper;
    private final FileMapper fileMapper;
    private final UserMapper userMapper;
    private final DeletedFileRegistry deletedFileRegistry;
    private final AuditService auditService;

    public PermissionService(PermissionMapper permissionMapper,
                             FileMapper fileMapper,
                             UserMapper userMapper,
                             DeletedFileRegistry deletedFileRegistry,
                             AuditService auditService) {
        this.permissionMapper = permissionMapper;
        this.fileMapper = fileMapper;
        this.userMapper = userMapper;
        this.deletedFileRegistry = deletedFileRegistry;
        this.auditService = auditService;
    }

    /**
     * Grants (or re-grants) one receiver. Returns the authoritative row, so the
     * response is identical for "new" and "updated" grants.
     */
    @Transactional
    public PermissionView grant(AuthenticatedUser actor, long fileId, GrantPermissionRequest request) {
        FileRecord file;
        try {
            file = requireManageable(actor, fileId);
        } catch (ApiException denied) {
            auditManageDenied(actor, AuditActions.PERMISSION_GRANT, fileId, denied);
            throw denied;
        }
        if (request == null) {
            auditPermission(actor, AuditActions.PERMISSION_GRANT, fileId,
                    AuditActions.DENIED, null);
            throw ApiException.badRequest(INVALID_BODY);
        }

        User grantee;
        try {
            grantee = findActiveGrantee(request.granteeUsername());
        } catch (ApiException invalidGrantee) {
            auditPermission(actor, AuditActions.PERMISSION_GRANT, fileId,
                    AuditActions.DENIED, AuditActions.BAD_GRANTEE);
            throw invalidGrantee;
        }
        if (grantee.getId().equals(actor.id())) {
            auditPermission(actor, AuditActions.PERMISSION_GRANT, fileId,
                    AuditActions.DENIED, AuditActions.BAD_GRANTEE);
            throw ApiException.badRequest(SELF_GRANT);
        }
        if (grantee.getId().equals(file.getOwnerId())) {
            auditPermission(actor, AuditActions.PERMISSION_GRANT, fileId,
                    AuditActions.DENIED, AuditActions.BAD_GRANTEE);
            throw ApiException.badRequest(OWNER_RECEIVER);
        }
        String permission;
        try {
            permission = parsePermission(request.permission());
        } catch (ApiException invalidPermission) {
            auditPermission(actor, AuditActions.PERMISSION_GRANT, fileId,
                    AuditActions.DENIED, null);
            throw invalidPermission;
        }
        LocalDateTime expiresAt;
        try {
            expiresAt = parseExpiry(request.expiresAt());
        } catch (ApiException invalidExpiry) {
            auditPermission(actor, AuditActions.PERMISSION_GRANT, fileId,
                    AuditActions.DENIED, null);
            throw invalidExpiry;
        }

        try {
            FilePermission existing = permissionMapper.findByFileAndGrantee(file.getId(), grantee.getId());
            if (existing == null) {
                FilePermission row = new FilePermission();
                row.setFileId(file.getId());
                row.setGranteeId(grantee.getId());
                row.setGrantedBy(actor.id());
                row.setPermission(permission);
                row.setExpiresAt(expiresAt);
                try {
                    permissionMapper.insert(row);
                } catch (DuplicateKeyException concurrentGrant) {
                    // Another request created the unique row first; apply the same
                    // upsert semantics instead of failing the caller.
                    permissionMapper.regrant(file.getId(), grantee.getId(), actor.id(), permission, expiresAt);
                }
            } else {
                permissionMapper.regrant(file.getId(), grantee.getId(), actor.id(), permission, expiresAt);
            }

            FilePermission saved = permissionMapper.findByFileAndGrantee(file.getId(), grantee.getId());
            if (saved == null) {
                throw ApiException.internalError();
            }
            auditPermission(actor, AuditActions.PERMISSION_GRANT, fileId,
                    AuditActions.SUCCESS, null);
            return PermissionView.from(saved, grantee.getUsername());
        } catch (ApiException failure) {
            auditPermission(actor, AuditActions.PERMISSION_GRANT, fileId,
                    AuditActions.FAILURE,
                    failure.status() == 404 ? AuditActions.OBJECT_MISSING : null);
            throw failure;
        }
    }

    /** Sets {@code revoked_at}; the next read is denied immediately. */
    @Transactional
    public void revoke(AuthenticatedUser actor, long fileId, long granteeId) {
        FileRecord file;
        try {
            file = requireManageable(actor, fileId);
        } catch (ApiException denied) {
            auditManageDenied(actor, AuditActions.PERMISSION_REVOKE, fileId, denied);
            throw denied;
        }
        if (permissionMapper.revoke(file.getId(), granteeId, LocalDateTime.now()) != 1) {
            // 10-spec §3.7.2: already revoked / absent -> 404 for an authorized caller.
            auditPermission(actor, AuditActions.PERMISSION_REVOKE, fileId,
                    AuditActions.DENIED, AuditActions.OBJECT_MISSING);
            throw ApiException.notFound();
        }
        auditPermission(actor, AuditActions.PERMISSION_REVOKE, fileId,
                AuditActions.SUCCESS, null);
    }

    /**
     * P4-⑦ detail page: the currently effective grants of one file. The
     * authorization decision is the same {@link #requireManageable} used by
     * grant/revoke (owner or ADMIN); this method only reads, it never changes a
     * grant. A denial is audited as {@code ACCESS_DENIED / NOT_OWNER}.
     */
    public List<GrantRow> listActive(AuthenticatedUser actor, long fileId) {
        try {
            requireManageable(actor, fileId);
        } catch (ApiException denied) {
            auditManageDenied(actor, AuditActions.ACCESS_DENIED, fileId, denied);
            throw denied;
        }
        LocalDateTime now = LocalDateTime.now();
        return permissionMapper.findActiveByFile(fileId, now).stream()
                .map(permission -> {
                    User grantee = userMapper.findById(permission.getGranteeId());
                    return new GrantRow(
                            permission.getGranteeId(),
                            grantee == null ? "" : grantee.getUsername(),
                            permission.getPermission(),
                            permission.getExpiresAt() == null
                                    ? null
                                    : permission.getExpiresAt().format(DISPLAY_TIME));
                })
                .toList();
    }

    /** Display-only row for the detail page; no hash/session/storage field. */
    public record GrantRow(long granteeId, String grantee, String permission, String expiresAt) {
    }

    /** Owner or ADMIN may manage; everyone else gets the frozen file-level 403. */
    private FileRecord requireManageable(AuthenticatedUser actor, long fileId) {
        FileRecord file = fileMapper.findById(fileId);
        if (file == null) {
            if (deletedFileRegistry.ownerMatches(fileId, actor.id())) {
                throw ApiException.notFound();
            }
            throw ApiException.fileForbidden();
        }
        if (file.getOwnerId().equals(actor.id()) || ROLE_ADMIN.equals(actor.role())) {
            return file;
        }
        throw ApiException.fileForbidden();
    }

    private User findActiveGrantee(String rawUsername) {
        String username = rawUsername == null ? "" : rawUsername.trim().toLowerCase(Locale.ROOT);
        if (username.isEmpty() || username.length() > 32) {
            throw ApiException.badRequest(RECEIVER_INVALID);
        }
        User grantee = userMapper.findByUsername(username);
        if (grantee == null || !STATUS_ACTIVE.equals(grantee.getStatus())) {
            throw ApiException.badRequest(RECEIVER_INVALID);
        }
        return grantee;
    }

    private static String parsePermission(String rawPermission) {
        String permission = rawPermission == null ? "" : rawPermission.trim().toUpperCase(Locale.ROOT);
        if (!VIEW.equals(permission) && !DOWNLOAD.equals(permission)) {
            throw ApiException.badRequest(PERMISSION_INVALID);
        }
        return permission;
    }

    /**
     * {@code null}/blank = no expiry. Otherwise an ISO-8601 offset date-time in
     * the future and no more than 365 days out (10-spec §3.7.1).
     */
    private static LocalDateTime parseExpiry(String rawExpiresAt) {
        if (rawExpiresAt == null || rawExpiresAt.isBlank()) {
            return null;
        }
        try {
            OffsetDateTime expiresAt = OffsetDateTime.parse(rawExpiresAt.trim());
            OffsetDateTime now = OffsetDateTime.now();
            if (!expiresAt.isAfter(now) || expiresAt.isAfter(now.plusDays(365))) {
                throw ApiException.badRequest(EXPIRY_INVALID);
            }
            return expiresAt.atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        } catch (DateTimeParseException invalid) {
            throw ApiException.badRequest(EXPIRY_INVALID);
        }
    }

    private void auditPermission(AuthenticatedUser actor, String action, long fileId,
                                 String result, String reasonCode) {
        auditService.record(actor, action, AuditActions.FILE,
                Long.toString(fileId), result, reasonCode);
    }

    /** Non-owner / non-admin management attempt, including "拒绝转授". */
    private void auditManageDenied(AuthenticatedUser actor, String action, long fileId,
                                   ApiException failure) {
        String reason = failure.status() == 404 ? AuditActions.OBJECT_MISSING : AuditActions.NOT_OWNER;
        auditPermission(actor, action, fileId, AuditActions.DENIED, reason);
    }
}
