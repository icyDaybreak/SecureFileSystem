package com.sfs.acceptance;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.sfs.audit.AuditWriter;
import com.sfs.service.AuditService;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D-01 regression (docs/evidence/defects.md): authentication events must use the
 * same fail-open write path as every other audit event.
 *
 * <p>P5 pinned the defect here as a characterization test: {@code AuthService}
 * called {@link AuditWriter} directly, so an audit-store outage turned a valid
 * login into HTTP 500. P6-0 routes the login / failure / lock / password-change
 * events through {@link AuditService}, and this class now asserts the intended
 * behaviour instead of the defect:</p>
 *
 * <ul>
 *   <li>valid credentials + throwing writer → 200 and one
 *       {@code audit write failed} warning;</li>
 *   <li>wrong password + throwing writer → 401, locked account → 429 (the
 *       business outcome never becomes 500).</li>
 * </ul>
 *
 * <p>The class name is kept so the P5 evidence pointers still resolve.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditAuthFailClosedTest extends AcceptanceTestSupport {

    @TestConfiguration
    static class AlwaysFailingWriterConfig {
        @Bean
        @Primary
        AuditWriter failingAuditWriter() {
            return event -> {
                throw new IllegalStateException("D-01 regression injection: audit store unavailable");
            };
        }
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void validLoginStillSucceedsWhenAuditWriterThrows() throws Exception {
        String username = uniqueUsername("authfail");
        String password = generatedPassword();
        register(username, password);

        ListAppender<ILoggingEvent> warnings = attach(AuditService.class);
        try {
            mvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsBytes(Map.of(
                                    "username", username,
                                    "password", password))).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.username").value(username));
        } finally {
            detach(AuditService.class, warnings);
        }

        assertTrue(warnings.list.stream()
                        .map(ILoggingEvent::getFormattedMessage)
                        .anyMatch(message -> message.startsWith("audit write failed action=LOGIN_SUCCESS")),
                "an audit-store outage must be a warning log, never a 500 for a valid login");
    }

    @Test
    void wrongPasswordAndLockedAccountKeepTheirStatusWhenAuditWriterThrows() throws Exception {
        String username = uniqueUsername("authfail2");
        String password = generatedPassword();
        register(username, password);

        // Five bad attempts reach the 5-failure threshold: every one is 401.
        for (int attempt = 1; attempt <= 5; attempt++) {
            mvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsBytes(Map.of(
                                    "username", username,
                                    "password", password + attempt))).with(csrf()))
                    .andExpect(status().isUnauthorized());
        }

        // The correct password on a locked account is 429, also without a 500.
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", username,
                                "password", password))).with(csrf()))
                .andExpect(status().isTooManyRequests());
    }

    private static ListAppender<ILoggingEvent> attach(Class<?> loggerType) {
        Logger logger = (Logger) LoggerFactory.getLogger(loggerType);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    private static void detach(Class<?> loggerType, ListAppender<ILoggingEvent> appender) {
        ((Logger) LoggerFactory.getLogger(loggerType)).detachAppender(appender);
        appender.stop();
    }
}
