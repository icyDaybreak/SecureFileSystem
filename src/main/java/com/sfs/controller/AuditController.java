package com.sfs.controller;

import com.sfs.audit.AuditActions;
import com.sfs.dto.ApiException;
import com.sfs.dto.AuditLogPageView;
import com.sfs.security.AuthenticatedUser;
import com.sfs.security.SessionAuthManager;
import com.sfs.service.AuditService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * Admin audit query (10-spec §3.8.3, R-34).
 *
 * <p>Binds and parses only. The ADMIN check, the fixed ordering and the
 * {@code AUDIT_QUERY} self-audit live in {@link AuditService}; a normal user
 * receives 403 {@code 拒绝访问} without any audit data being read.</p>
 *
 * <p>The canonical path is {@code /api/admin/audit-logs}. {@code /api/audit}
 * is the same handler because the P4-⑤ work card names it; both are ADMIN-only
 * and both write the query audit row.</p>
 */
@RestController
public class AuditController {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_ACTOR_LENGTH = 32;
    private static final String PAGE_ERROR = "分页参数不合法";
    private static final String QUERY_ERROR = "请求不合法";

    private final AuditService auditService;
    private final SessionAuthManager sessionAuthManager;

    public AuditController(AuditService auditService, SessionAuthManager sessionAuthManager) {
        this.auditService = auditService;
        this.sessionAuthManager = sessionAuthManager;
    }

    @GetMapping(value = {"/api/admin/audit-logs", "/api/audit"},
            produces = "application/json;charset=UTF-8")
    public AuditLogPageView query(@RequestParam(required = false) String page,
                                  @RequestParam(required = false) String size,
                                  @RequestParam(required = false) String action,
                                  @RequestParam(required = false) String actor,
                                  @RequestParam(required = false) String actorId,
                                  @RequestParam(required = false) String from,
                                  @RequestParam(required = false) String to) {
        AuthenticatedUser currentUser = sessionAuthManager.requireCurrentUser();
        // Authorization before parsing: a non-admin always gets 403, even with
        // invalid filter values (no parameter oracle).
        auditService.requireAdmin(currentUser);
        return auditService.query(
                currentUser,
                parsePage(page),
                parseSize(size),
                parseAction(action),
                parseActor(actor),
                parseActorId(actorId),
                parseInstant(from, false),
                parseInstant(to, true));
    }

    private static int parsePage(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            if (value < 0) {
                throw ApiException.badRequest(PAGE_ERROR);
            }
            return value;
        } catch (NumberFormatException invalid) {
            throw ApiException.badRequest(PAGE_ERROR);
        }
    }

    private static int parseSize(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_PAGE_SIZE;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            if (value < 1 || value > MAX_PAGE_SIZE) {
                throw ApiException.badRequest(PAGE_ERROR);
            }
            return value;
        } catch (NumberFormatException invalid) {
            throw ApiException.badRequest(PAGE_ERROR);
        }
    }

    /** Optional filter; it must be one of the 14 §5.1 actions, never free text. */
    private static String parseAction(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!AuditActions.isAction(value)) {
            throw ApiException.badRequest(QUERY_ERROR);
        }
        return value;
    }

    private static String parseActor(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty() || value.length() > MAX_ACTOR_LENGTH) {
            throw ApiException.badRequest(QUERY_ERROR);
        }
        return value;
    }

    private static Long parseActorId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            long value = Long.parseLong(raw.trim());
            if (value <= 0) {
                throw ApiException.badRequest(QUERY_ERROR);
            }
            return value;
        } catch (NumberFormatException invalid) {
            throw ApiException.badRequest(QUERY_ERROR);
        }
    }

    /**
     * ISO-8601 offset date-time, local date-time or plain date. A plain date is
     * the whole day: start-of-day for {@code from}, end-of-day for {@code to}.
     */
    private static LocalDateTime parseInstant(String raw, boolean endOfDay) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        try {
            return OffsetDateTime.parse(value)
                    .atZoneSameInstant(ZoneId.systemDefault())
                    .toLocalDateTime();
        } catch (DateTimeParseException ignored) {
            // Try the next accepted form.
        }
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException ignored) {
            // Try a plain date.
        }
        try {
            LocalDate date = LocalDate.parse(value);
            return endOfDay ? date.atTime(LocalTime.MAX) : date.atStartOfDay();
        } catch (DateTimeParseException invalid) {
            throw ApiException.badRequest(QUERY_ERROR);
        }
    }
}
