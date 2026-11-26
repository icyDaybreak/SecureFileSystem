package com.sfs.service;

import com.sfs.audit.AuditActions;
import com.sfs.dto.ApiException;
import com.sfs.dto.UpdateUserStatusRequest;
import com.sfs.entity.User;
import com.sfs.mapper.UserMapper;
import com.sfs.security.ActiveSessionRegistry;
import com.sfs.security.AuthenticatedUser;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Admin account enable/disable (10-spec §3.8.2, R-07).
 *
 * <p>Authorization and the anti-lockout rules live here, never in the
 * controller:</p>
 * <ul>
 *   <li>only an {@code ADMIN} may change a status;</li>
 *   <li>an admin cannot disable itself;</li>
 *   <li>the last {@code ACTIVE} admin cannot be disabled;</li>
 *   <li>a successful {@code DISABLED} change invalidates every live session of
 *       the target immediately, so the next request is already 401 rather than
 *       waiting for the per-request status gate.</li>
 * </ul>
 *
 * <p>Each attempt writes one §5.1 audit row: success
 * {@code USER_STATUS_CHANGE/USER/SUCCESS}, a rejected business rule
 * {@code USER_STATUS_CHANGE/USER/FAILURE} (no reason code — the §5.5
 * vocabulary has none for anti-lockout), and a non-admin call
 * {@code ACCESS_DENIED/USER/DENIED/ROLE_DENIED}. No password hash, request
 * body or session id is ever placed in a column.</p>
 */
@Service
public class AdminUserService {

    private static final String ROLE_ADMIN = "ADMIN";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_DISABLED = "DISABLED";

    private static final String INVALID_BODY = "请求不合法";
    private static final String INVALID_STATUS = "状态值不合法";
    private static final String SELF_DISABLE = "不能禁用当前管理员账户";
    private static final String LAST_ADMIN = "不能禁用最后一个启用的管理员账户";

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final DateTimeFormatter ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private final UserMapper userMapper;
    private final ActiveSessionRegistry sessionRegistry;
    private final AuditService auditService;

    /**
     * Serializes the "count active admins, then update" pair so two concurrent
     * mutual-disable requests cannot both observe two admins and leave zero.
     * Process-local, consistent with the other P4 registries (single instance;
     * see 00-progress §2.4 A7).
     */
    private final Object lastAdminLock = new Object();

    public AdminUserService(UserMapper userMapper,
                            ActiveSessionRegistry sessionRegistry,
                            AuditService auditService) {
        this.userMapper = userMapper;
        this.sessionRegistry = sessionRegistry;
        this.auditService = auditService;
    }

    /**
     * P4-⑦ admin list (10-spec §3.8.1). ADMIN only; a non-admin attempt is
     * audited as {@code ACCESS_DENIED / ROLE_DENIED} and receives the frozen
     * 403 before any row is read. The row projection contains only the five
     * public fields — no password hash, lock counter or lock timestamp.
     */
    public Page list(AuthenticatedUser actor, int page, int size) {
        requireAdminForList(actor);
        int safePage = Math.max(page, 0);
        int safeSize = size < 1 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        long total = userMapper.countAll();
        List<Summary> items = userMapper
                .findPage(safeSize, (long) safePage * safeSize)
                .stream()
                .map(AdminUserService::toSummary)
                .toList();
        int totalPages = total == 0 ? 0 : (int) ((total + safeSize - 1) / safeSize);
        return new Page(items, safePage, safeSize, total, totalPages);
    }

    /** Exactly the five fields of 10-spec §3.8.1. */
    public record Summary(long id, String username, String role, String status, String createdAt) {
    }

    public record Page(List<Summary> items, int page, int size, long total, int totalPages) {
    }

    private static Summary toSummary(User user) {
        String createdAt = user.getCreatedAt() == null
                ? null
                : user.getCreatedAt()
                        .atZone(ZoneId.systemDefault())
                        .toOffsetDateTime()
                        .format(ISO_OFFSET);
        return new Summary(user.getId(), user.getUsername(), user.getRole(), user.getStatus(), createdAt);
    }

    /**
     * Applies one status change and returns the target row with the new status
     * already applied. The controller maps only {@code id/username/status} into
     * the response; the hash never leaves this method.
     */
    public User updateStatus(AuthenticatedUser actor, long targetId, UpdateUserStatusRequest request) {
        requireAdmin(actor, targetId);

        String status;
        try {
            status = parseStatus(request);
        } catch (ApiException invalid) {
            auditFailure(actor, targetId);
            throw invalid;
        }

        User target = userMapper.findById(targetId);
        if (target == null) {
            auditFailure(actor, targetId);
            throw ApiException.notFound();
        }

        if (STATUS_DISABLED.equals(status)) {
            if (target.getId() != null && target.getId().longValue() == actor.id()) {
                auditFailure(actor, targetId);
                throw ApiException.badRequest(SELF_DISABLE);
            }
            if (ROLE_ADMIN.equals(target.getRole())) {
                // Re-read under the lock: two concurrent mutual-disable
                // requests must not both observe two admins and leave zero.
                synchronized (lastAdminLock) {
                    if (isLastActiveAdmin(userMapper.findById(targetId))) {
                        auditFailure(actor, targetId);
                        throw ApiException.badRequest(LAST_ADMIN);
                    }
                    userMapper.updateStatus(targetId, status);
                }
            } else {
                userMapper.updateStatus(targetId, status);
            }
        } else {
            userMapper.updateStatus(targetId, status);
        }
        target.setStatus(status);

        if (STATUS_DISABLED.equals(status)) {
            // R-07: the old sessions must be dead before the response returns.
            sessionRegistry.invalidateAll(targetId);
        }

        auditService.record(actor, AuditActions.USER_STATUS_CHANGE, AuditActions.USER,
                Long.toString(targetId), AuditActions.SUCCESS, null);
        return target;
    }

    private void requireAdmin(AuthenticatedUser actor, long targetId) {
        if (actor == null || !ROLE_ADMIN.equals(actor.role())) {
            auditService.record(actor, AuditActions.ACCESS_DENIED, AuditActions.USER,
                    Long.toString(targetId), AuditActions.DENIED, AuditActions.ROLE_DENIED);
            throw ApiException.forbidden();
        }
    }

    /**
     * P4-⑦ page boundary: authorize before parsing {@code page}, so a non-admin
     * always receives the frozen 403 and never a parameter-validation 400.
     * {@link #list} calls the same check again; for an ADMIN both checks are
     * side-effect free, and for a non-admin this method throws before any row
     * is read or any parameter is parsed.
     */
    public void requireListAccess(AuthenticatedUser actor) {
        requireAdminForList(actor);
    }

    /** List has no target row: the denied event carries a null resource_id. */
    private void requireAdminForList(AuthenticatedUser actor) {
        if (actor == null || !ROLE_ADMIN.equals(actor.role())) {
            auditService.record(actor, AuditActions.ACCESS_DENIED, AuditActions.USER,
                    null, AuditActions.DENIED, AuditActions.ROLE_DENIED);
            throw ApiException.forbidden();
        }
    }

    private static String parseStatus(UpdateUserStatusRequest request) {
        if (request == null || request.status() == null) {
            throw ApiException.badRequest(INVALID_BODY);
        }
        if (!STATUS_ACTIVE.equals(request.status()) && !STATUS_DISABLED.equals(request.status())) {
            throw ApiException.badRequest(INVALID_STATUS);
        }
        return request.status();
    }

    private boolean isLastActiveAdmin(User target) {
        return target != null
                && ROLE_ADMIN.equals(target.getRole())
                && STATUS_ACTIVE.equals(target.getStatus())
                && userMapper.countActiveAdmins() <= 1;
    }

    private void auditFailure(AuthenticatedUser actor, long targetId) {
        auditService.record(actor, AuditActions.USER_STATUS_CHANGE, AuditActions.USER,
                Long.toString(targetId), AuditActions.FAILURE, null);
    }
}
