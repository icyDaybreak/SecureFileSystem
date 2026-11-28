package com.sfs.acceptance;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P5-4b: audit commit order. The writer runs with REQUIRES_NEW, so a denial
 * row is already committed when the business transaction later throws and
 * rolls back. This test pins the observable half of that trade-off: the 409
 * response and the audit row both exist after the request failed.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditCommitOrderAcceptanceTest extends CleanupBTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void integrityFailureAuditIsCommittedEvenThoughTheRequestFails() throws Exception {
        String username = uniqueUsername("auditorder");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        long id = upload(session, "audit-order.pdf", "application/pdf",
                samplePdf(2048, "P5-AUDIT-ORDER-CANARY"));

        Path object = objectPath(storageKey(id));
        byte[] stored = Files.readAllBytes(object);
        stored[stored.length / 2] ^= 0x01;
        Files.write(object, stored);

        int before = countIntegrityFailures(username);
        mockMvc.perform(get("/api/files/" + id + "/content").session(session))
                .andExpect(status().isConflict());
        int after = countIntegrityFailures(username);

        assertEquals(before + 1, after,
                "INTEGRITY_FAILURE must be committed (REQUIRES_NEW) although the request rolled back");
    }

    private int countIntegrityFailures(String actor) {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action='INTEGRITY_FAILURE' AND actor_name=?",
                Integer.class, actor);
        return n == null ? 0 : n;
    }
}
