package com.sfs.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sfs.audit.AuditActions;
import com.sfs.dto.ApiErrors;
import com.sfs.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Denied requests (CSRF failure, role denial) get the fixed 403 JSON body from
 * 10-spec §3.2. Business logic must not run before this point.
 */
@Component
public class JsonAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;
    private final AuditService auditService;

    public JsonAccessDeniedHandler(ObjectMapper objectMapper, AuditService auditService) {
        this.objectMapper = objectMapper;
        this.auditService = auditService;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        // TC-R30: a CSRF-denied state change is itself an audited denial. Other
        // security-chain denials are recorded as ROLE_DENIED. Audit failure is
        // fail-open inside AuditService, so the frozen 403 is still returned.
        String reason = accessDeniedException instanceof CsrfException
                ? AuditActions.CSRF
                : AuditActions.ROLE_DENIED;
        auditService.recordDenied(request, reason);
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json;charset=UTF-8");
        objectMapper.writeValue(response.getWriter(), ApiErrors.FORBIDDEN);
    }
}
