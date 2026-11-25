package com.sfs.controller;

import com.sfs.dto.GrantPermissionRequest;
import com.sfs.dto.PermissionView;
import com.sfs.security.AuthenticatedUser;
import com.sfs.security.SessionAuthManager;
import com.sfs.service.PermissionService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * File-level permission REST endpoints (10-spec §3.7).
 *
 * <p>Binds only; authentication is enforced by the security chain, object
 * authorization by {@link PermissionService}. The response DTO cannot carry a
 * hash, session or storage field.</p>
 */
@RestController
public class PermissionController {

    private final PermissionService permissionService;
    private final SessionAuthManager sessionAuthManager;

    public PermissionController(PermissionService permissionService,
                                SessionAuthManager sessionAuthManager) {
        this.permissionService = permissionService;
        this.sessionAuthManager = sessionAuthManager;
    }

    @PostMapping(value = "/api/files/{id}/permissions", produces = "application/json;charset=UTF-8")
    public ResponseEntity<PermissionView> grant(@PathVariable long id,
                                                @RequestBody GrantPermissionRequest request) {
        AuthenticatedUser actor = sessionAuthManager.requireCurrentUser();
        return ResponseEntity.status(HttpStatus.CREATED).body(permissionService.grant(actor, id, request));
    }

    @DeleteMapping("/api/files/{id}/permissions/{granteeId}")
    public ResponseEntity<Void> revoke(@PathVariable long id, @PathVariable long granteeId) {
        AuthenticatedUser actor = sessionAuthManager.requireCurrentUser();
        permissionService.revoke(actor, id, granteeId);
        return ResponseEntity.noContent().build();
    }
}
