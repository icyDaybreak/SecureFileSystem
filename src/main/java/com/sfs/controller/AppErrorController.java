package com.sfs.controller;

import com.sfs.dto.ApiError;
import com.sfs.dto.ApiErrors;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * Replaces Boot's whitelabel error page. Content negotiation:
 *
 * <ul>
 *   <li>an {@code Accept} containing {@code text/html} gets a small HTML page
 *       (status label + frozen {@link ApiError} message + two safe links);</li>
 *   <li>{@code /api/**} or an explicit {@code application/json} keeps the
 *       fixed 10-spec §3.2 JSON body;</li>
 *   <li>a 401 HTML request is redirected to {@code /login}.</li>
 * </ul>
 *
 * <p>Neither variant contains a stack trace, exception class, request path,
 * SQL, user input or version. The page only ever shows one of the frozen
 * {@link ApiErrors} messages; a reason that is not in {@link #SAFE_MESSAGES}
 * is replaced by the status default. The message is HTML-escaped.</p>
 */
@RestController
public class AppErrorController implements ErrorController {

    private static final MediaType HTML = new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);

    /** The only sentences the HTML page may print (card step 6). */
    static final Set<String> SAFE_MESSAGES = Set.of(
            ApiErrors.VALIDATION_ERROR.message(),
            ApiErrors.UNAUTHENTICATED.message(),
            ApiErrors.AUTHENTICATION_FAILED.message(),
            ApiErrors.FORBIDDEN.message(),
            ApiErrors.FILE_FORBIDDEN.message(),
            ApiErrors.NOT_FOUND.message(),
            ApiErrors.INTEGRITY_FAILURE.message(),
            ApiErrors.PAYLOAD_TOO_LARGE.message(),
            ApiErrors.ACCOUNT_LOCKED.message(),
            ApiErrors.INTERNAL_ERROR.message());

    @RequestMapping("/error")
    public ResponseEntity<?> error(HttpServletRequest request) {
        int status = statusOf(request);
        boolean htmlRequest = wantsHtml(request);
        if (status == 401 && htmlRequest) {
            return redirectToLogin();
        }
        ApiError error = ApiErrors.forStatus(status);
        if (wantsJson(request, htmlRequest)) {
            return ApiErrors.json(status, error);
        }
        return html(status, messageFor(request, error));
    }

    static ResponseEntity<String> html(int status, String message) {
        return ResponseEntity.status(status)
                .contentType(HTML)
                .body(htmlPage(status, message));
    }

    /**
     * Standalone error page: no JavaScript, no inline style (CSP
     * {@code default-src 'self'}), only the status label, one frozen message
     * and the two navigation links. Every dynamic value is escaped even though
     * the caller passes constants.
     */
    static String htmlPage(int status, String message) {
        String code = Integer.toString(status);
        String safeMessage = HtmlUtils.htmlEscape(message, StandardCharsets.UTF_8.name());
        return """
                <!doctype html>
                <html lang="zh-CN">
                <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>错误 %s · 安全文件管理</title>
                <link rel="stylesheet" href="/css/app.css">
                </head>
                <body>
                <main class="page error-page">
                <p class="section-mark">请求未完成</p>
                <h1 class="page-title">%s</h1>
                <p class="page-lede">%s</p>
                <nav class="error-actions" aria-label="错误页操作">
                <a class="btn btn-primary" href="/files">返回文件列表</a>
                <a class="btn btn-quiet" href="/login">返回登录</a>
                </nav>
                </main>
                </body>
                </html>
                """.formatted(code, code, safeMessage);
    }

    static ResponseEntity<?> redirectToLogin() {
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create("/login"))
                .build();
    }

    private static int statusOf(HttpServletRequest request) {
        Object value = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        return value instanceof Integer status ? status : 500;
    }

    /**
     * A browser sends {@code Accept: text/html,...}; a program sending a
     * wildcard or {@code application/json} must keep the JSON body.
     */
    static boolean wantsHtml(HttpServletRequest request) {
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        return accept != null && accept.toLowerCase(Locale.ROOT).contains(MediaType.TEXT_HTML_VALUE);
    }

    private static boolean wantsJson(HttpServletRequest request, boolean html) {
        if (html) {
            return false;
        }
        // On an error dispatch getRequestURI() is "/error"; the original target
        // is kept in ERROR_REQUEST_URI.
        String uri = (String) request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        if (uri == null) {
            uri = request.getRequestURI();
        }
        String contextPath = request.getContextPath();
        String path = contextPath.isEmpty() ? uri : uri.substring(contextPath.length());
        if (path.equals("/api") || path.startsWith("/api/")) {
            return true;
        }
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        return accept != null && accept.contains(MediaType.APPLICATION_JSON_VALUE);
    }

    /**
     * Only an {@link ApiError} constant may be displayed. A 404 from a page
     * handler can carry a framework reason (path or resource name), so anything
     * outside the frozen vocabulary falls back to the status default.
     */
    private static String messageFor(HttpServletRequest request, ApiError fallback) {
        Object reason = request.getAttribute(RequestDispatcher.ERROR_MESSAGE);
        if (reason instanceof String text && SAFE_MESSAGES.contains(text)) {
            return text;
        }
        return fallback.message();
    }
}
