package com.sfs.service;

import com.sfs.audit.AuditActions;
import com.sfs.audit.AuditEvent;
import com.sfs.audit.AuditLogEntry;
import com.sfs.audit.AuditWriter;
import com.sfs.dto.ApiException;
import com.sfs.dto.AuditLogPageView;
import com.sfs.dto.AuditLogView;
import com.sfs.mapper.AuditLogMapper;
import com.sfs.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The single audit entry point (10-spec §5.1–§5.5, §3.8.3).
 *
 * <ul>
 *   <li><b>Write</b>: copies caller-supplied values into the 9 whitelisted
 *       columns only. Column widths are enforced here ({@code actor_name}
 *       ≤32, {@code source_ip} ≤45, {@code user_agent} ≤255), CR/LF are
 *       stripped and only §5.1/§5.5 vocabulary is accepted. Nothing from the
 *       request body, Cookie, Authorization header or file content can reach a
 *       column.</li>
 *   <li><b>Fail-open</b>: any writer failure is caught and logged as
 *       {@code action/result/class} only; the business outcome is unchanged.</li>
 *   <li><b>Query</b>: ADMIN only, fixed {@code created_at DESC, id DESC}
 *       ordering, page size 1–100 (default 20), and every successful query
 *       writes one {@code AUDIT_QUERY} row (R-34).</li>
 * </ul>
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private static final int MAX_ACTOR_NAME = 32;
    private static final int MAX_SOURCE_IP = 45;
    private static final int MAX_USER_AGENT = 255;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final String ROLE_ADMIN = "ADMIN";
    private static final Pattern RESOURCE_ID = Pattern.compile("^[0-9]{1,64}$");

    private final AuditWriter auditWriter;
    private final AuditLogMapper auditLogMapper;

    public AuditService(AuditWriter auditWriter, AuditLogMapper auditLogMapper) {
        this.auditWriter = auditWriter;
        this.auditLogMapper = auditLogMapper;
    }

    // ---------------------------------------------------------------------
    // Write side
    // ---------------------------------------------------------------------

    /** Authenticated actor; request IP/UA are read from the current request. */
    public void record(AuthenticatedUser actor, String action, String resourceType,
                       String resourceId, String result, String reasonCode) {
        HttpServletRequest request = currentRequest();
        write(actor == null ? null : actor.id(),
                actor == null ? null : actor.username(),
                action, resourceType, resourceId, result,
                request == null ? null : request.getRemoteAddr(),
                request == null ? null : request.getHeader("User-Agent"),
                reasonCode);
    }

    /** Explicit source values (login events use the submitted username). */
    public void record(Long actorId, String actorName, String action, String resourceType,
                       String resourceId, String result, String sourceIp,
                       String userAgent, String reasonCode) {
        write(actorId, actorName, action, resourceType, resourceId, result,
                sourceIp, userAgent, reasonCode);
    }

    /**
     * Best-effort event for paths where only the security context is available
     * (for example the container-level 413 handler). Anonymous events use the
     * system actor name.
     */
    public void recordCurrentActor(String action, String resourceType, String resourceId,
                                   String result, String reasonCode) {
        record(currentPrincipal(), action, resourceType, resourceId, result, reasonCode);
    }

    /**
     * Security-chain denial (CSRF or an authorization rule). The MVC request
     * attributes may not be bound this early, so the servlet request is passed
     * explicitly for source_ip/user_agent. The actor is the authenticated
     * principal; anonymous CSRF failures use the system actor name.
     */
    public void recordDenied(HttpServletRequest request, String reasonCode) {
        AuthenticatedUser actor = currentPrincipal();
        write(actor == null ? null : actor.id(),
                actor == null ? null : actor.username(),
                AuditActions.ACCESS_DENIED,
                AuditActions.USER,
                actor == null ? null : Long.toString(actor.id()),
                AuditActions.DENIED,
                request == null ? null : request.getRemoteAddr(),
                request == null ? null : request.getHeader("User-Agent"),
                reasonCode);
    }

    private void write(Long actorId, String actorName, String action, String resourceType,
                       String resourceId, String result, String sourceIp,
                       String userAgent, String reasonCode) {
        if (!AuditActions.isAction(action)
                || !AuditActions.isResourceType(resourceType)
                || !AuditActions.isResult(result)
                || (reasonCode != null && !AuditActions.isReasonCode(reasonCode))) {
            // A call-site literal outside the closed vocabulary is a defect.
            // Fail-open: drop the row rather than make the DB reject it.
            log.warn("audit event rejected action={} result={}", action, result);
            return;
        }
        try {
            auditWriter.write(new AuditEvent(
                    actorId,
                    sanitizeActorName(actorName),
                    action,
                    resourceType,
                    sanitizeResourceId(resourceId),
                    result,
                    sanitizeSourceIp(sourceIp),
                    sanitizeUserAgent(userAgent),
                    reasonCode));
        } catch (RuntimeException failure) {
            // Never log the value, SQL or stack; only the closed vocabulary.
            log.warn("audit write failed action={} result={} class={}",
                    action, result, failure.getClass().getSimpleName());
        }
    }

    // ---------------------------------------------------------------------
    // Query side (R-34)
    // ---------------------------------------------------------------------

    /**
     * Role gate for the admin audit endpoint. Exposed separately so the
     * controller can reject a non-admin before parsing query parameters: an
     * ordinary user must always see 403, never a parameter-validation 400.
     */
    public void requireAdmin(AuthenticatedUser actor) {
        if (actor == null || !ROLE_ADMIN.equals(actor.role())) {
            record(actor, AuditActions.ACCESS_DENIED, AuditActions.AUDIT_LOG,
                    null, AuditActions.DENIED, AuditActions.ROLE_DENIED);
            throw ApiException.forbidden();
        }
    }

    /**
     * ADMIN-only audit query. A non-admin caller receives the frozen 403 body
     * and the attempt itself is recorded as {@code ACCESS_DENIED /
     * ROLE_DENIED}; no audit data is read before the role check.
     */
    public AuditLogPageView query(AuthenticatedUser actor, int page, int size,
                                  String action, String actorName, Long actorId,
                                  LocalDateTime from, LocalDateTime to) {
        requireAdmin(actor);

        int safePage = Math.max(page, 0);
        int safeSize = size < 1 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        long offset = (long) safePage * safeSize;

        long total = auditLogMapper.count(action, actorName, actorId, from, to);
        List<AuditLogView> items = auditLogMapper
                .findPage(action, actorName, actorId, from, to, safeSize, offset)
                .stream()
                .map(AuditLogView::from)
                .toList();
        int totalPages = total == 0 ? 0 : (int) ((total + safeSize - 1) / safeSize);

        // R-34: reading the audit log is itself an audited event.
        record(actor, AuditActions.AUDIT_QUERY, AuditActions.AUDIT_LOG,
                null, AuditActions.SUCCESS, null);
        return new AuditLogPageView(items, safePage, safeSize, total, totalPages);
    }

    // ---------------------------------------------------------------------
    // Sanitizers (10-spec §5.2, §5.4)
    // ---------------------------------------------------------------------

    private static AuthenticatedUser currentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
            return user;
        }
        return null;
    }

    private static HttpServletRequest currentRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletRequest) {
            return servletRequest.getRequest();
        }
        return null;
    }

    static String sanitizeActorName(String raw) {
        if (raw == null) {
            return "system";
        }
        String value = raw.replace("\r", "").replace("\n", "").trim();
        if (value.length() > MAX_ACTOR_NAME) {
            value = value.substring(0, MAX_ACTOR_NAME);
        }
        return value.isEmpty() ? "system" : value;
    }

    static String sanitizeSourceIp(String raw) {
        if (raw == null || raw.isBlank()) {
            return "unknown";
        }
        String value = raw.replace("\r", "").replace("\n", "");
        return value.length() > MAX_SOURCE_IP ? value.substring(0, MAX_SOURCE_IP) : value;
    }

    static String sanitizeUserAgent(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.replace("\r", "").replace("\n", "");
        return value.length() > MAX_USER_AGENT ? value.substring(0, MAX_USER_AGENT) : value;
    }

    /** Only a decimal id may occupy {@code resource_id} (no names/paths/hashes). */
    static String sanitizeResourceId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        return RESOURCE_ID.matcher(value).matches() ? value : null;
    }
}
