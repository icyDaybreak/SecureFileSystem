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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P7-A6/L1: the two remaining fail-open entry points, logout and password
 * change, must keep their business outcome when the audit store throws.
 *
 * <p>P6-0 fixed the authentication path (D-01). These two events are written by
 * {@link AuditService} as well, so a throwing {@link AuditWriter} must produce
 * exactly one {@code audit write failed} warning and no half-written
 * {@code audit_logs} row. The status codes are the product's own: page logout
 * redirects 302 to {@code /login}, password change answers 204 No Content (the
 * card's "200/302" means "not 500").</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditFailOpenLogoutPasswordTest extends AcceptanceTestSupport {

    @TestConfiguration
    static class AlwaysFailingWriterConfig {
        @Bean
        @Primary
        AuditWriter failingAuditWriter() {
            return event -> {
                throw new IllegalStateException("P7-L1 fault injection: audit store unavailable");
            };
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void pageLogoutStillRedirectsAndInvalidatesSessionWhenAuditWriterThrows() throws Exception {
        String username = uniqueUsername("logoutfail");
        String password = generatedPassword();
        long userId = register(username, password);
        MockHttpSession session = login(username, password);

        ListAppender<ILoggingEvent> warnings = attach(AuditService.class);
        try {
            mvc.perform(post("/files/logout").session(session).with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login"));
        } finally {
            detach(AuditService.class, warnings);
        }

        assertTrue(warnings.list.stream()
                        .map(ILoggingEvent::getFormattedMessage)
                        .anyMatch(message -> message.startsWith("audit write failed action=LOGOUT")),
                "a throwing audit store must be a warning, not a 500 on logout");
        assertTrue(session.isInvalid(), "logout must still invalidate the server-side session");
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        assertEquals(0, auditRowsFor(userId),
                "a failed audit write must not leave a partial audit_logs row");
    }

    @Test
    void passwordChangeStillSucceedsAndInvalidatesSessionsWhenAuditWriterThrows() throws Exception {
        String username = uniqueUsername("pwdfail");
        String oldPassword = generatedPassword();
        String newPassword = generatedPassword();
        long userId = register(username, oldPassword);
        MockHttpSession session = login(username, oldPassword);

        ListAppender<ILoggingEvent> warnings = attach(AuditService.class);
        try {
            mvc.perform(put("/api/auth/password")
                            .session(session)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsBytes(Map.of(
                                    "oldPassword", oldPassword,
                                    "newPassword", newPassword))))
                    .andExpect(status().isNoContent());
        } finally {
            detach(AuditService.class, warnings);
        }

        assertTrue(warnings.list.stream()
                        .map(ILoggingEvent::getFormattedMessage)
                        .anyMatch(message -> message.startsWith("audit write failed action=PASSWORD_CHANGE")),
                "a throwing audit store must be a warning, not a 500 on password change");
        assertTrue(session.isInvalid(),
                "password change must still invalidate every session, including this one");
        mvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", username,
                                "password", oldPassword))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", username,
                                "password", newPassword))))
                .andExpect(status().isOk());
        assertEquals(0, auditRowsFor(userId),
                "a failed audit write must not leave a partial audit_logs row");
    }

    private int auditRowsFor(long userId) {
        Integer rows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE actor_id = ?", Integer.class, userId);
        return rows == null ? 0 : rows;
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
