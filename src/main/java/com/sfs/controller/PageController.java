package com.sfs.controller;

import com.sfs.audit.AuditActions;
import com.sfs.dto.ApiErrors;
import com.sfs.dto.ApiException;
import com.sfs.dto.AuditLogPageView;
import com.sfs.dto.AuthResult;
import com.sfs.dto.FileMetadata;
import com.sfs.dto.FilePageView;
import com.sfs.dto.GrantPermissionRequest;
import com.sfs.dto.LoginRequest;
import com.sfs.dto.RegisterRequest;
import com.sfs.dto.UpdateUserStatusRequest;
import com.sfs.security.AuthenticatedUser;
import com.sfs.security.SessionAuthManager;
import com.sfs.service.AdminUserService;
import com.sfs.service.AuditService;
import com.sfs.service.AuthService;
import com.sfs.service.FileService;
import com.sfs.service.PermissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

/**
 * Thymeleaf page layer (P4-⑦).
 *
 * <p>Pages are display and form plumbing only. Every permission decision,
 * upload validation, credential check and audit write is delegated to the
 * existing service layer; this controller never re-implements a rule. It only
 * binds form fields, turns an {@link ApiException} into an HTML status, and
 * redirects after a successful state change.</p>
 *
 * <p>Forms use {@code th:action}; Spring Security's
 * {@code CsrfRequestDataValueProcessor} injects the hidden {@code _csrf} field
 * automatically, so no template writes a token by hand.</p>
 */
@Controller
public class PageController {

    private static final int FILE_PAGE_SIZE = FileService.PAGE_SIZE;
    private static final int AUDIT_PAGE_SIZE = 20;
    private static final int USER_PAGE_SIZE = 20;
    private static final int MAX_QUERY_LENGTH = 100;
    private static final int MAX_ACTOR_LENGTH = 32;
    private static final String PAGE_ERROR = "分页参数不合法";
    private static final String LOGIN_FAILED = "用户名或口令错误";
    private static final String EXPIRY_ERROR = "过期时间不合法";

    private static final List<ActionOption> ACTION_OPTIONS = List.of(
            new ActionOption(AuditActions.LOGIN_SUCCESS, "登录成功"),
            new ActionOption(AuditActions.LOGIN_FAILURE, "登录失败"),
            new ActionOption(AuditActions.LOGIN_LOCKED, "登录锁定"),
            new ActionOption(AuditActions.LOGOUT, "退出"),
            new ActionOption(AuditActions.PASSWORD_CHANGE, "改密"),
            new ActionOption(AuditActions.USER_STATUS_CHANGE, "账户启停"),
            new ActionOption(AuditActions.FILE_UPLOAD, "上传"),
            new ActionOption(AuditActions.FILE_DOWNLOAD, "下载"),
            new ActionOption(AuditActions.FILE_DELETE, "删除文件"),
            new ActionOption(AuditActions.PERMISSION_GRANT, "授权"),
            new ActionOption(AuditActions.PERMISSION_REVOKE, "撤销授权"),
            new ActionOption(AuditActions.ACCESS_DENIED, "拒绝访问"),
            new ActionOption(AuditActions.INTEGRITY_FAILURE, "完整性失败"),
            new ActionOption(AuditActions.AUDIT_QUERY, "查询审计"));

    private final AuthService authService;
    private final SessionAuthManager sessionAuthManager;
    private final FileService fileService;
    private final PermissionService permissionService;
    private final AuditService auditService;
    private final AdminUserService adminUserService;

    public PageController(AuthService authService,
                          SessionAuthManager sessionAuthManager,
                          FileService fileService,
                          PermissionService permissionService,
                          AuditService auditService,
                          AdminUserService adminUserService) {
        this.authService = authService;
        this.sessionAuthManager = sessionAuthManager;
        this.fileService = fileService;
        this.permissionService = permissionService;
        this.auditService = auditService;
        this.adminUserService = adminUserService;
    }

    // ------------------------------------------------------------------
    // Authentication pages
    // ------------------------------------------------------------------

    @GetMapping("/login")
    public String loginPage(@RequestParam(required = false) String registered, Model model) {
        addChrome(model);
        model.addAttribute("registered", registered != null);
        return "login";
    }

    @PostMapping("/login")
    public String login(@RequestParam(required = false) String username,
                        @RequestParam(required = false) String password,
                        HttpServletRequest request,
                        HttpServletResponse response,
                        Model model) {
        try {
            AuthResult result = authService.authenticate(
                    new LoginRequest(username, password),
                    request.getRemoteAddr(),
                    request.getHeader("User-Agent"));
            sessionAuthManager.signIn(result, request, response);
            return "redirect:/files";
        } catch (ApiException failure) {
            addChrome(model);
            model.addAttribute("loginError", loginMessage(failure));
            model.addAttribute("username", username == null ? "" : username);
            return "login";
        }
    }

    @GetMapping("/register")
    public String registerPage(Model model) {
        addChrome(model);
        return "register";
    }

    @PostMapping("/register")
    public String register(@RequestParam(required = false) String username,
                           @RequestParam(required = false) String password,
                           Model model) {
        try {
            authService.register(new RegisterRequest(username, password));
            return "redirect:/login?registered=1";
        } catch (ApiException failure) {
            addChrome(model);
            model.addAttribute("registerError", failure.error().message());
            model.addAttribute("username", username == null ? "" : username);
            return "register";
        }
    }

    /** POST-only page logout (HTML forms cannot issue DELETE). */
    @PostMapping("/files/logout")
    public String logout(HttpServletRequest request, HttpServletResponse response) {
        AuthenticatedUser user = sessionAuthManager.requireCurrentUser();
        authService.logout(user, request.getRemoteAddr(), request.getHeader("User-Agent"));
        sessionAuthManager.signOut(request, response);
        return "redirect:/login";
    }

    // ------------------------------------------------------------------
    // File pages
    // ------------------------------------------------------------------

    @GetMapping("/files")
    public String files(@RequestParam(required = false) String page,
                        @RequestParam(required = false) String q,
                        Model model) {
        AuthenticatedUser user = sessionAuthManager.requireCurrentUser();
        int pageNumber = parsePage(page);
        String query = parseQuery(q);
        FilePageView filePage = fileService.list(user, pageNumber, FILE_PAGE_SIZE, query);

        addChrome(model, user);
        model.addAttribute("filePage", filePage);
        model.addAttribute("pageNumber", pageNumber);
        model.addAttribute("q", query == null ? "" : query);
        model.addAttribute("prevPage", Math.max(pageNumber - 1, 0));
        model.addAttribute("nextPage", pageNumber + 1);
        return "files";
    }

    @PostMapping("/files")
    public Object upload(@RequestParam(value = "file", required = false) MultipartFile file,
                         RedirectAttributes redirect) {
        AuthenticatedUser user = sessionAuthManager.requireCurrentUser();
        if (file == null) {
            redirect.addFlashAttribute("flashError", "请选择要上传的文件");
            return "redirect:/files";
        }
        try {
            fileService.upload(user, file);
            redirect.addFlashAttribute("flashNotice", "文件已上传");
        } catch (ApiException failure) {
            if (failure.status() == HttpStatus.PAYLOAD_TOO_LARGE.value()) {
                // CR-003: with the container cap above 10 MB, a browser
                // 10 MB + 1 upload reaches this branch. A real 413 page keeps
                // the status the API also returns; the message is unchanged
                // and FileService already wrote the OVERSIZE audit row.
                return AppErrorController.html(413, failure.error().message());
            }
            redirect.addFlashAttribute("flashError", failure.error().message());
        }
        return "redirect:/files";
    }

    @GetMapping("/files/{id}")
    public String fileDetail(@PathVariable long id, Model model) {
        AuthenticatedUser user = sessionAuthManager.requireCurrentUser();
        FileMetadata file;
        try {
            file = fileService.detail(user, id);
        } catch (ApiException failure) {
            throw pageError(failure);
        }

        boolean canManage = canManage(file, user);
        List<PermissionService.GrantRow> grants = List.of();
        if (canManage) {
            try {
                grants = permissionService.listActive(user, id);
            } catch (ApiException failure) {
                throw pageError(failure);
            }
        }

        addChrome(model, user);
        model.addAttribute("file", file);
        model.addAttribute("canManage", canManage);
        model.addAttribute("grants", grants);
        return "file-detail";
    }

    @PostMapping("/files/{id}/delete")
    public String deleteFile(@PathVariable long id, RedirectAttributes redirect) {
        AuthenticatedUser user = sessionAuthManager.requireCurrentUser();
        try {
            fileService.delete(user, id);
            redirect.addFlashAttribute("flashNotice", "文件已删除");
        } catch (ApiException failure) {
            redirect.addFlashAttribute("flashError", failure.error().message());
        }
        return "redirect:/files";
    }

    @PostMapping("/files/{id}/permissions")
    public String grant(@PathVariable long id,
                        @RequestParam(required = false) String granteeUsername,
                        @RequestParam(required = false) String permission,
                        @RequestParam(required = false) String expiresAt,
                        RedirectAttributes redirect) {
        AuthenticatedUser user = sessionAuthManager.requireCurrentUser();
        try {
            permissionService.grant(user, id,
                    new GrantPermissionRequest(granteeUsername, permission, normalizeExpiry(expiresAt)));
            redirect.addFlashAttribute("flashNotice", "授权已保存");
        } catch (ApiException failure) {
            redirect.addFlashAttribute("flashError", failure.error().message());
        }
        return "redirect:/files/" + id;
    }

    @PostMapping("/files/{id}/permissions/{granteeId}/revoke")
    public String revoke(@PathVariable long id,
                         @PathVariable long granteeId,
                         RedirectAttributes redirect) {
        AuthenticatedUser user = sessionAuthManager.requireCurrentUser();
        try {
            permissionService.revoke(user, id, granteeId);
            redirect.addFlashAttribute("flashNotice", "授权已撤销");
        } catch (ApiException failure) {
            redirect.addFlashAttribute("flashError", failure.error().message());
        }
        return "redirect:/files/" + id;
    }

    // ------------------------------------------------------------------
    // Admin pages
    // ------------------------------------------------------------------

    @GetMapping("/admin/audit")
    public String audit(@RequestParam(required = false) String page,
                        @RequestParam(required = false) String action,
                        @RequestParam(required = false) String actor,
                        Model model) {
        AuthenticatedUser user = sessionAuthManager.requireCurrentUser();
        try {
            // Role before parameter parsing: a normal user must see 403, never
            // a parameter-validation 400 (same order as AuditController).
            auditService.requireAdmin(user);
        } catch (ApiException failure) {
            throw pageError(failure);
        }
        int pageNumber = parsePage(page);
        String actionFilter = parseAction(action);
        String actorFilter = parseActor(actor);
        AuditLogPageView auditPage = auditService.query(user, pageNumber, AUDIT_PAGE_SIZE,
                actionFilter, actorFilter, null, null, null);

        addChrome(model, user);
        model.addAttribute("auditPage", auditPage);
        model.addAttribute("pageNumber", pageNumber);
        model.addAttribute("actionOptions", ACTION_OPTIONS);
        model.addAttribute("selectedAction", actionFilter == null ? "" : actionFilter);
        model.addAttribute("actorFilter", actorFilter == null ? "" : actorFilter);
        model.addAttribute("prevPage", Math.max(pageNumber - 1, 0));
        model.addAttribute("nextPage", pageNumber + 1);
        return "admin/audit";
    }

    @GetMapping("/admin/users")
    public String users(@RequestParam(required = false) String page, Model model) {
        AuthenticatedUser user = sessionAuthManager.requireCurrentUser();
        try {
            // Same order as audit(): role before parameter parsing, so a normal
            // user always sees 403 and never 400 for a malformed page.
            adminUserService.requireListAccess(user);
        } catch (ApiException failure) {
            throw pageError(failure);
        }
        int pageNumber = parsePage(page);
        AdminUserService.Page userPage;
        try {
            userPage = adminUserService.list(user, pageNumber, USER_PAGE_SIZE);
        } catch (ApiException failure) {
            throw pageError(failure);
        }

        addChrome(model, user);
        model.addAttribute("userPage", userPage);
        model.addAttribute("pageNumber", pageNumber);
        model.addAttribute("prevPage", Math.max(pageNumber - 1, 0));
        model.addAttribute("nextPage", pageNumber + 1);
        return "admin/users";
    }

    @PostMapping("/admin/users/{id}/status")
    public String changeStatus(@PathVariable long id,
                               @RequestParam(required = false) String status,
                               RedirectAttributes redirect) {
        AuthenticatedUser user = sessionAuthManager.requireCurrentUser();
        try {
            adminUserService.updateStatus(user, id, new UpdateUserStatusRequest(status));
            redirect.addFlashAttribute("flashNotice", "账户状态已更新");
        } catch (ApiException failure) {
            redirect.addFlashAttribute("flashError", failure.error().message());
        }
        return "redirect:/admin/users";
    }

    // ------------------------------------------------------------------
    // Binding/formatting helpers
    // ------------------------------------------------------------------

    private static boolean canManage(FileMetadata file, AuthenticatedUser user) {
        return file.owner().equals(user.username()) || "ADMIN".equals(user.role());
    }

    private static String loginMessage(ApiException failure) {
        // Locked is not a credential mismatch: the API already exposes 429, so
        // the page keeps its precise wait message. Every other failure is the
        // same sentence, which is what the card requires.
        if (failure.status() == 429) {
            return failure.error().message();
        }
        return LOGIN_FAILED;
    }

    private static int parsePage(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            if (value < 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, PAGE_ERROR);
            }
            return value;
        } catch (NumberFormatException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, PAGE_ERROR);
        }
    }

    private static String parseQuery(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > MAX_QUERY_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, PAGE_ERROR);
        }
        return value;
    }

    private static String parseAction(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!AuditActions.isAction(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return value;
    }

    private static String parseActor(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty() || value.length() > MAX_ACTOR_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return value;
    }

    /**
     * {@code datetime-local} sends a local date-time; the service requires an
     * ISO-8601 offset. This is binding, not validation: an unparseable value is
     * still rejected by the service with the frozen 400 message.
     */
    private static String normalizeExpiry(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        try {
            return OffsetDateTime.parse(value).toString();
        } catch (DateTimeParseException ignored) {
            // Try the datetime-local form next.
        }
        try {
            return LocalDateTime.parse(value)
                    .atZone(ZoneId.systemDefault())
                    .toOffsetDateTime()
                    .toString();
        } catch (DateTimeParseException invalid) {
            throw ApiException.badRequest(EXPIRY_ERROR);
        }
    }

    private static ResponseStatusException pageError(ApiException failure) {
        HttpStatus status = HttpStatus.resolve(failure.status());
        // Keep the frozen ApiError reason so the HTML error page can show the
        // precise sentence (e.g. "文件不存在或无权访问") instead of a generic
        // status label. AppErrorController only renders reasons it recognizes
        // as ApiError constants, never arbitrary exception text.
        return new ResponseStatusException(
                status == null ? HttpStatus.INTERNAL_SERVER_ERROR : status,
                failure.error().message());
    }

    private static void addChrome(Model model) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.getPrincipal() instanceof AuthenticatedUser user) {
            addChrome(model, user);
            return;
        }
        model.addAttribute("isAdmin", false);
    }

    private static void addChrome(Model model, AuthenticatedUser user) {
        model.addAttribute("currentUser", user);
        model.addAttribute("isAdmin", "ADMIN".equals(user.role()));
    }

    /**
     * Container-level multipart 413 fallback (10-spec §3.6.2, CR-003). The
     * service-level 10 MB cap is an {@link ApiException} caught by
     * {@link #upload}; container-level overflows are normally rejected before
     * parsing by {@code UploadSizeGuardFilter} (Content-Length > 12 MB, or a
     * chunked body with no length), so this handler is defense-in-depth for a
     * changed filter order or container cap. Unlike the JSON API this stays a
     * page: redirect back to the list with the same frozen message, so the list
     * (and the upload form) remains usable instead of becoming a dead-end 413
     * event. This path never reaches {@link FileService}, so it writes its own
     * OVERSIZE audit row.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public String uploadTooLarge(RedirectAttributes redirect) {
        auditService.recordCurrentActor(AuditActions.FILE_UPLOAD, AuditActions.FILE,
                null, AuditActions.DENIED, AuditActions.OVERSIZE);
        redirect.addFlashAttribute("flashError", ApiErrors.PAYLOAD_TOO_LARGE.message());
        return "redirect:/files";
    }

    /** Display-only label for the audit action filter. */
    public record ActionOption(String value, String label) {
    }
}
