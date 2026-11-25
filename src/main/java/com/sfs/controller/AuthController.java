package com.sfs.controller;

import com.sfs.dto.AuthResult;
import com.sfs.dto.CsrfTokenView;
import com.sfs.dto.LoginRequest;
import com.sfs.dto.PasswordChangeRequest;
import com.sfs.dto.RegisterRequest;
import com.sfs.dto.SessionUserView;
import com.sfs.dto.UserCreatedView;
import com.sfs.security.AuthenticatedUser;
import com.sfs.security.SessionAuthManager;
import com.sfs.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentication REST endpoints (10-spec §3.5). Controllers only bind JSON,
 * delegate decisions to {@link AuthService} and session mechanics to
 * {@link SessionAuthManager}; they never touch a mapper.
 */
@RestController
@RequestMapping(value = "/api/auth", produces = "application/json;charset=UTF-8")
public class AuthController {

    private final AuthService authService;
    private final SessionAuthManager sessionAuthManager;

    public AuthController(AuthService authService, SessionAuthManager sessionAuthManager) {
        this.authService = authService;
        this.sessionAuthManager = sessionAuthManager;
    }

    @GetMapping("/csrf")
    public CsrfTokenView csrf(CsrfToken csrfToken) {
        return new CsrfTokenView(csrfToken.getToken(), csrfToken.getHeaderName(), csrfToken.getParameterName());
    }

    @PostMapping("/register")
    public ResponseEntity<UserCreatedView> register(@RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public SessionUserView login(@RequestBody LoginRequest request,
                                 HttpServletRequest httpRequest,
                                 HttpServletResponse httpResponse) {
        AuthResult result = authService.authenticate(request,
                httpRequest.getRemoteAddr(), httpRequest.getHeader("User-Agent"));
        sessionAuthManager.signIn(result, httpRequest, httpResponse);
        return authService.currentUserView(result.user());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        // Read the principal before signOut clears the SecurityContext so the
        // LOGOUT event carries the real actor (10-spec §3.5.4).
        AuthenticatedUser currentUser = sessionAuthManager.requireCurrentUser();
        authService.logout(currentUser, request.getRemoteAddr(), request.getHeader("User-Agent"));
        sessionAuthManager.signOut(request, response);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(@RequestBody PasswordChangeRequest request,
                                               HttpServletRequest httpRequest,
                                               HttpServletResponse response) {
        AuthenticatedUser currentUser = sessionAuthManager.requireCurrentUser();
        authService.changePassword(request, currentUser,
                httpRequest.getRemoteAddr(), httpRequest.getHeader("User-Agent"));
        // Password change invalidates every session of the user, including this one.
        sessionAuthManager.invalidateAllSessions(currentUser.id(), response);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public SessionUserView me() {
        return authService.currentUserView(sessionAuthManager.requireCurrentUser());
    }
}
