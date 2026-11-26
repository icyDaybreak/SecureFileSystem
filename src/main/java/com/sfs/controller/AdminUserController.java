package com.sfs.controller;

import com.sfs.dto.ApiException;
import com.sfs.dto.UpdateUserStatusRequest;
import com.sfs.entity.User;
import com.sfs.security.AuthenticatedUser;
import com.sfs.security.SessionAuthManager;
import com.sfs.service.AdminUserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin user-management endpoints (10-spec §3.8).
 *
 * <p>Only status changes belong to P4-⑥; the list endpoint and the Thymeleaf
 * management page are separate cards. The controller binds the path/body and
 * delegates every decision to {@link AdminUserService}.</p>
 *
 * <p>Path shape: the work card requires {@code PUT}; 10-spec §3.4/§3.8.2 names
 * {@code PATCH}. Both verbs map to this one handler, so the card and the
 * written spec agree without changing the spec. CSRF is enforced by the
 * security chain for both.</p>
 */
@RestController
@RequestMapping(value = "/api/admin/users", produces = "application/json;charset=UTF-8")
public class AdminUserController {

    private static final String PAGE_ERROR = "分页参数不合法";

    private final AdminUserService adminUserService;
    private final SessionAuthManager sessionAuthManager;

    public AdminUserController(AdminUserService adminUserService,
                               SessionAuthManager sessionAuthManager) {
        this.adminUserService = adminUserService;
        this.sessionAuthManager = sessionAuthManager;
    }

    /** P4-⑦ L7: the admin user list (10-spec §3.8.1). */
    @GetMapping
    public AdminUserService.Page list(@RequestParam(required = false) String page,
                                      @RequestParam(required = false) String size) {
        AuthenticatedUser actor = sessionAuthManager.requireCurrentUser();
        return adminUserService.list(actor, parsePage(page), parseSize(size));
    }

    @RequestMapping(value = "/{id}/status",
            method = {RequestMethod.PUT, RequestMethod.PATCH})
    public UserStatusView updateStatus(@PathVariable long id,
                                       @RequestBody(required = false) UpdateUserStatusRequest request) {
        AuthenticatedUser actor = sessionAuthManager.requireCurrentUser();
        User target = adminUserService.updateStatus(actor, id, request);
        return new UserStatusView(target.getId(), target.getUsername(), target.getStatus());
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
            return 20;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            if (value < 1 || value > 100) {
                throw ApiException.badRequest(PAGE_ERROR);
            }
            return value;
        } catch (NumberFormatException invalid) {
            throw ApiException.badRequest(PAGE_ERROR);
        }
    }

    /** Exactly the three fields of 10-spec §3.8.2; no hash or lock columns. */
    public record UserStatusView(long id, String username, String status) {
    }
}
