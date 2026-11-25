package com.sfs.controller;

import com.sfs.dto.ApiException;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Fallback for unknown {@code /api/**} routes (CR-002, A1=A).
 *
 * <p>Without this mapping Spring MVC sends an authenticated {@code /api/no-such}
 * to the static-resource handler, which raises {@code NoResourceFoundException}
 * and produces a body-less 404. The spec requires the frozen JSON body. This
 * controller only matches when no more specific handler exists; every real API
 * mapping wins over the {@code /api/**} pattern.</p>
 */
@RestController
public class ApiFallbackController {

    @RequestMapping({"/api", "/api/**"})
    public void notFound() {
        // Handled by GlobalExceptionHandler -> 404 {"code":"NOT_FOUND",...}.
        throw ApiException.notFound();
    }
}
