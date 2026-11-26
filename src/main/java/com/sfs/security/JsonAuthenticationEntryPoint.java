package com.sfs.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sfs.dto.ApiErrors;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Locale;

/**
 * Unauthenticated requests (R-08): programmatic API requests get the fixed 401
 * JSON body, page requests are redirected to {@code /login}. A request whose
 * {@code Accept} contains {@code text/html} is treated as a browser even on an
 * API URL, so navigating to a protected download link lands on the login page
 * instead of a JSON body (P4-⑦-fix). Never a stack trace, path or reason
 * detail.
 */
@Component
public class JsonAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    public JsonAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        if (wantsHtml(request)) {
            response.sendRedirect("/login");
            return;
        }
        String path = pathWithinApplication(request);
        if (path.equals("/api") || path.startsWith("/api/")) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            objectMapper.writeValue(response.getWriter(), ApiErrors.UNAUTHENTICATED);
            return;
        }
        response.sendRedirect("/login");
    }

    /** Same simple test the REST error path uses: browser, not program. */
    private static boolean wantsHtml(HttpServletRequest request) {
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        return accept != null && accept.toLowerCase(Locale.ROOT).contains(MediaType.TEXT_HTML_VALUE);
    }

    static String pathWithinApplication(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }
}
