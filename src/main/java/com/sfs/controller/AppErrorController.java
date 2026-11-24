package com.sfs.controller;

import com.sfs.dto.ApiError;
import com.sfs.dto.ApiErrors;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * Replaces Boot's whitelabel error page. Requests below {@code /api} (or asking
 * for JSON) get the §3.2 body; page requests get a minimal HTML page. Neither
 * variant contains a stack trace, exception class, request path or version.
 */
@RestController
public class AppErrorController implements ErrorController {

    private static final String HTML_TEMPLATE =
            "<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"UTF-8\">"
                    + "<title>错误 %d</title></head><body><h1>%d</h1><p>%s</p></body></html>";

    @RequestMapping("/error")
    public ResponseEntity<?> error(HttpServletRequest request) {
        int status = statusOf(request);
        ApiError error = ApiErrors.forStatus(status);
        if (wantsJson(request)) {
            return ApiErrors.json(status, error);
        }
        MediaType html = new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);
        return ResponseEntity.status(status)
                .contentType(html)
                .body(String.format(HTML_TEMPLATE, status, status, error.message()));
    }

    private static int statusOf(HttpServletRequest request) {
        Object value = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        return value instanceof Integer status ? status : 500;
    }

    private static boolean wantsJson(HttpServletRequest request) {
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
        String accept = request.getHeader("Accept");
        return accept != null && accept.contains(MediaType.APPLICATION_JSON_VALUE);
    }
}
