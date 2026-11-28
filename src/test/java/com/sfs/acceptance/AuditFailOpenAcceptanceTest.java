package com.sfs.acceptance;

import com.sfs.audit.AuditWriter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockHttpSession;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P5-4b: fail-open on the non-auth paths.
 *
 * <p>The injected writer lets the first few writes through (so the session can
 * be established) and then fails for every later event. Upload, download and
 * list must still succeed because consumer services go through
 * {@code AuditService}, which swallows writer failures.</p>
 *
 * <p>Auth events take the same path since P6-0 (D-01): {@code AuthService} used
 * to call {@link AuditWriter} directly, which left the credential path
 * fail-closed while every other event was fail-open. It now records through
 * {@code AuditService} too, and the positive regression lives in
 * {@code AuditAuthFailClosedTest}.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditFailOpenAcceptanceTest extends AcceptanceTestSupport {

    private static final int WRITES_BEFORE_FAILURE = 5;

    @TestConfiguration
    static class FailAfterNConfig {
        @Bean
        @Primary
        AuditWriter failingAuditWriter() {
            AtomicInteger writes = new AtomicInteger();
            return event -> {
                if (writes.incrementAndGet() > WRITES_BEFORE_FAILURE) {
                    throw new IllegalStateException("P5 fault injection: audit store unavailable");
                }
            };
        }
    }

    @Test
    void uploadDownloadAndListSurviveWriterFailure() throws Exception {
        String username = uniqueUsername("failopen");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        long id = upload(session, "failopen.pdf", "application/pdf",
                samplePdf(2048, "P5-FAILOPEN-CANARY"));
        assertTrue(id > 0);

        mockMvc.perform(get("/api/files/" + id + "/content").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/files?page=0").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk());
    }
}
