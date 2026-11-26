package com.sfs.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sfs.audit.AuditActions;
import com.sfs.dto.ApiError;
import com.sfs.dto.ApiErrors;
import com.sfs.service.AuditService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Early rejection for multipart bodies larger than the container request cap
 * (CR-003, 13 MB). It runs before {@code CsrfFilter} so a huge body is never
 * parsed just to read the {@code _csrf} parameter.
 *
 * <p>It is deliberately not a size check for the 10 MB business limit: a
 * browser upload of 10 MB + 1 must pass the container and CSRF checks so the
 * existing {@code FileService} limit answers 413. Only requests above the
 * container {@code max-request-size} are answered here, unparsed.</p>
 *
 * <p>Anonymous requests are left to the security chain, preserving the
 * existing 401 JSON / 302 login behaviour. Authenticated rejections write one
 * {@code FILE_UPLOAD / FILE / DENIED / OVERSIZE} audit row, mirroring the
 * container-level 413 handler. The HTML body mirrors the standalone error page
 * rendered by {@code AppErrorController}; the text comes from the shared
 * {@link ApiErrors} constant.</p>
 */
public final class UploadSizeGuardFilter extends OncePerRequestFilter {

    /** Mirrors {@code spring.servlet.multipart.max-request-size: 13MB}. */
    static final long MAX_REQUEST_BYTES = 13L * 1024 * 1024;

    private static final int PAYLOAD_TOO_LARGE = 413;

    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public UploadSizeGuardFilter(AuditService auditService, ObjectMapper objectMapper) {
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!isMultipart(request)) {
            return true;
        }
        long contentLength = request.getContentLengthLong();
        // A chunked request has no length; it cannot be judged without reading
        // the body, so the container/application limits still apply later.
        return contentLength < 0 || contentLength <= MAX_REQUEST_BYTES;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!isAuthenticated()) {
            // Anonymous uploads must keep the security chain's 401/302 answer.
            filterChain.doFilter(request, response);
            return;
        }
        auditService.recordCurrentActor(AuditActions.FILE_UPLOAD, AuditActions.FILE,
                null, AuditActions.DENIED, AuditActions.OVERSIZE);
        reject(request, response);
    }

    private static boolean isAuthenticated() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null
                && authentication.getPrincipal() instanceof AuthenticatedUser;
    }

    private static boolean isMultipart(HttpServletRequest request) {
        String contentType = request.getContentType();
        return contentType != null
                && contentType.toLowerCase(Locale.ROOT)
                .startsWith(MediaType.MULTIPART_FORM_DATA_VALUE);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
        ApiError error = ApiErrors.PAYLOAD_TOO_LARGE;
        response.setStatus(PAYLOAD_TOO_LARGE);
        if (wantsHtml(request)) {
            byte[] body = htmlPage(error.message()).getBytes(StandardCharsets.UTF_8);
            response.setContentType("text/html;charset=UTF-8");
            response.setContentLength(body.length);
            response.getOutputStream().write(body);
            return;
        }
        byte[] body = objectMapper.writeValueAsBytes(error);
        response.setContentType("application/json;charset=UTF-8");
        response.setContentLength(body.length);
        response.getOutputStream().write(body);
    }

    /** Same rule as the error controller: a browser advertises text/html. */
    private static boolean wantsHtml(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        return accept != null && accept.toLowerCase(Locale.ROOT).contains(MediaType.TEXT_HTML_VALUE);
    }

    /**
     * Mirrors {@code AppErrorController}'s standalone page. Kept local so the
     * security package does not depend on the controller layer; only the frozen
     * message is dynamic and it is HTML-escaped.
     */
    private static String htmlPage(String message) {
        String safeMessage = HtmlUtils.htmlEscape(message, StandardCharsets.UTF_8.name());
        return """
                <!doctype html>
                <html lang="zh-CN">
                <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>错误 413 · 安全文件管理</title>
                <link rel="stylesheet" href="/css/app.css">
                </head>
                <body>
                <main class="page error-page">
                <p class="section-mark">请求未完成</p>
                <h1 class="page-title">413</h1>
                <p class="page-lede">%s</p>
                <nav class="error-actions" aria-label="错误页操作">
                <a class="btn btn-primary" href="/files">返回文件列表</a>
                <a class="btn btn-quiet" href="/login">返回登录</a>
                </nav>
                </main>
                </body>
                </html>
                """.formatted(safeMessage);
    }
}
