package com.sfs.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sfs.security.ApiAuthenticationFilter;
import com.sfs.security.JsonAccessDeniedHandler;
import com.sfs.security.JsonAuthenticationEntryPoint;
import com.sfs.security.UploadSizeGuardFilter;
import com.sfs.service.AuditService;
import org.springframework.boot.web.servlet.ServletListenerRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.session.HttpSessionEventPublisher;

/**
 * Real session + CSRF chain for P4-① (10-spec §3.1, §6.3, §6.4, §6.6).
 *
 * <ul>
 *   <li>CSRF: {@link HttpSessionCsrfTokenRepository}, header
 *       {@code X-CSRF-TOKEN}, parameter {@code _csrf}; every state change
 *       requires a token, login/register included.</li>
 *   <li>Auth: session context kept in {@code HttpSession}; unauthenticated API
 *       calls get 401 JSON, protected pages redirect to {@code /login}.</li>
 *   <li>Headers: the P3 set is preserved, plus {@code Cache-Control: no-store}
 *       for authenticated responses.</li>
 * </ul>
 *
 * <p>P3 security headers: nosniff, DENY framing, CSP, no-referrer,
 * Permissions-Policy.</p>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        // 10-spec §6.1: BCrypt cost 10, 60-character hash only.
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public CsrfTokenRepository csrfTokenRepository() {
        HttpSessionCsrfTokenRepository repository = new HttpSessionCsrfTokenRepository();
        repository.setHeaderName("X-CSRF-TOKEN");
        repository.setParameterName("_csrf");
        return repository;
    }

    @Bean
    public ServletListenerRegistrationBean<HttpSessionEventPublisher> httpSessionEventPublisher() {
        return new ServletListenerRegistrationBean<>(new HttpSessionEventPublisher());
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   SecurityContextRepository securityContextRepository,
                                                   CsrfTokenRepository csrfTokenRepository,
                                                   JsonAuthenticationEntryPoint authenticationEntryPoint,
                                                   JsonAccessDeniedHandler accessDeniedHandler,
                                                   AuditService auditService,
                                                   ObjectMapper objectMapper) throws Exception {
        http
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokenRepository))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        // Session id rotation is performed explicitly on login
                        // (SessionAuthManager.signIn) so we do not also let a
                        // filter rotate it a second time.
                        .sessionFixation(fixation -> fixation.none()))
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                // R-08: unauthenticated API calls must be 401 even for
                // state-changing methods that would otherwise fail CSRF first.
                .addFilterBefore(new ApiAuthenticationFilter(authenticationEntryPoint), CsrfFilter.class)
                // CR-003: reject a multipart body above the container file cap
                // (12 MB), or one with no Content-Length (chunked), before CSRF
                // triggers parsing. Authenticated only; the anonymous 401/302
                // answer still comes from the chain.
                .addFilterBefore(new UploadSizeGuardFilter(auditService, objectMapper), CsrfFilter.class)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/health", "/api/auth/csrf",
                                "/api/auth/register", "/api/auth/login",
                                "/login", "/register", "/error", "/favicon.ico",
                                "/css/**", "/js/**", "/images/**").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .requestMatchers("/files", "/files/**", "/admin/**").authenticated()
                        // §2.2-F: default deny. New routes must be added to the
                        // explicit public whitelist above instead of silently
                        // becoming reachable.
                        .anyRequest().denyAll())
                .headers(headers -> {
                    headers.contentTypeOptions(Customizer.withDefaults());
                    headers.frameOptions(frame -> frame.deny());
                    headers.referrerPolicy(referrer -> referrer
                            .policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER));
                    headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                            "default-src 'self'; object-src 'none'; base-uri 'self'; "
                                    + "frame-ancestors 'none'; form-action 'self'"));
                    headers.permissionsPolicy(permissions -> permissions.policy(
                            "camera=(), microphone=(), geolocation=()"));
                    headers.cacheControl(Customizer.withDefaults());
                });
        return http.build();
    }
}
