package com.sfs.acceptance;

import com.sfs.audit.AuditWriter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P5-4b characterization of defect D-01 (docs/evidence/defects.md).
 *
 * <p>{@code AuthService} writes login events straight to {@link AuditWriter}
 * instead of going through {@code AuditService}; an audit-store outage
 * therefore turns a valid login into HTTP 500. This test pins the *current*
 * behaviour so the follow-up fix card can flip it deliberately. It is not an
 * endorsement: the expected fail-open behaviour is 200 + a warning log.</p>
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
                throw new IllegalStateException("P5 fault injection: audit store unavailable");
            };
        }
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void validLoginReturns500WhenAuditWriterThrows() throws Exception {
        String username = uniqueUsername("authfail");
        String password = generatedPassword();
        register(username, password);

        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}").with(csrf()))
                .andExpect(status().isInternalServerError());
    }
}
