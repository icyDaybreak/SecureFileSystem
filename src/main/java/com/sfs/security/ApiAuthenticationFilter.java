package com.sfs.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Returns 401 for unauthenticated {@code /api/**} requests before the CSRF
 * filter runs (R-08).
 *
 * <p>Spring Security evaluates CSRF before authorization, so an unauthenticated
 * {@code PUT /api/auth/password} without a token would otherwise be 403. The
 * spec requires API callers without a session to always see 401; CSRF failures
 * remain 403 for authenticated callers. Public auth endpoints are skipped so
 * their CSRF failure still answers 403.</p>
 *
 * <p>Not a {@code @Component}: Spring Boot auto-registers every {@link jakarta.servlet.Filter}
 * bean with the servlet container, which would run this filter twice. It is
 * instantiated explicitly by {@code SecurityConfig} and added to the security
 * chain only.</p>
 */
public final class ApiAuthenticationFilter extends OncePerRequestFilter {

    private final JsonAuthenticationEntryPoint authenticationEntryPoint;

    public ApiAuthenticationFilter(JsonAuthenticationEntryPoint authenticationEntryPoint) {
        this.authenticationEntryPoint = authenticationEntryPoint;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !isApiPath(JsonAuthenticationEntryPoint.pathWithinApplication(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = JsonAuthenticationEntryPoint.pathWithinApplication(request);
        if (isPublicAuthEndpoint(path)) {
            filterChain.doFilter(request, response);
            return;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            authenticationEntryPoint.commence(request, response,
                    new InsufficientAuthenticationException("authentication required"));
            return;
        }
        filterChain.doFilter(request, response);
    }

    private static boolean isApiPath(String path) {
        return path.equals("/api") || path.startsWith("/api/");
    }

    private static boolean isPublicAuthEndpoint(String path) {
        return path.equals("/api/auth/csrf")
                || path.equals("/api/auth/register")
                || path.equals("/api/auth/login");
    }
}
