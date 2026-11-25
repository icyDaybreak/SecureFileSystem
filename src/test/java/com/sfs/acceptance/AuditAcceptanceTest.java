package com.sfs.acceptance;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P2 red skeleton for R-27, R-33 and R-34.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditAcceptanceTest extends AcceptanceTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void normalUserCannotQueryAuditLogs() throws Exception {
        String username = uniqueUsername("auditor");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        mockMvc.perform(get("/api/admin/audit-logs").session(session))
                .andExpect(status().isForbidden())
                .andExpect(content().string(not(containsString("\"items\""))));
    }

    @Test
    void adminAuditQueryReturnsFiveRequiredElements() throws Exception {
        String missing = uniqueUsername("ghost");
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", missing,
                                "password", generatedPassword()))))
                .andExpect(status().isUnauthorized());

        MockHttpSession adminSession = adminSession();
        MvcResult result = mockMvc.perform(get("/api/admin/audit-logs").session(adminSession))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = json(result).get("items");
        assertTrue(items.isArray() && items.size() >= 1, "audit query must return at least one event");
        JsonNode event = items.get(0);

        assertTrue(event.hasNonNull("actor"), "audit event must contain the actor");
        assertTrue(event.hasNonNull("action"), "audit event must contain the action");
        assertTrue(event.hasNonNull("resourceType"), "audit event must contain the resource type");
        assertTrue(event.hasNonNull("result"), "audit event must contain the result");
        assertTrue(event.hasNonNull("createdAt"), "audit event must contain the event time");
        assertTrue(event.hasNonNull("sourceIp"), "audit event must contain the source");
    }

    @Test
    void auditQueryIsItselfAudited() throws Exception {
        MockHttpSession adminSession = adminSession();
        mockMvc.perform(get("/api/admin/audit-logs").session(adminSession))
                .andExpect(status().isOk());

        MvcResult second = mockMvc.perform(get("/api/admin/audit-logs").session(adminSession))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = json(second).get("items");
        boolean found = false;
        for (JsonNode item : items) {
            if ("AUDIT_QUERY".equals(item.path("action").asText())) {
                found = true;
                break;
            }
        }
        assertTrue(found, "querying the audit log must itself produce an AUDIT_QUERY event");
    }

    @Test
    void csrfDeniedRequestIsAuditedAsCsrf() throws Exception {
        String username = uniqueUsername("csrf");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        Set<Path> before = objectFilesSnapshot();
        long fileId = upload(session, "csrf.pdf", "application/pdf",
                samplePdf(512, "csrf-canary"));
        newObjectAfter(before);

        long baseline = jdbcTemplate.queryForObject(
                "SELECT COALESCE(MAX(id), 0) FROM audit_logs", Long.class);
        mockMvc.perform(delete("/api/files/{id}", fileId).session(session))
                .andExpect(status().isForbidden());

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT actor_name, action, resource_type, result, source_ip, reason_code, created_at "
                        + "FROM audit_logs WHERE id > ? AND action='ACCESS_DENIED' "
                        + "AND reason_code='CSRF' AND actor_name=? ORDER BY id",
                baseline, username);
        assertEquals(1, rows.size(), "a CSRF denial must leave exactly one audit row");
        Map<String, Object> row = rows.get(0);
        assertEquals("ACCESS_DENIED", row.get("action"));
        assertEquals("DENIED", row.get("result"));
        assertEquals("CSRF", row.get("reason_code"));
        assertEquals(username, row.get("actor_name"));
        assertNotNull(row.get("resource_type"));
        assertNotNull(row.get("source_ip"));
        assertNotNull(row.get("created_at"));
    }

    @Test
    void nonceMismatchIsAuditedAsNonceMismatch() throws Exception {
        String username = uniqueUsername("nonceaudit");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        Set<Path> before = objectFilesSnapshot();
        long fileId = upload(session, "nonce-audit.pdf", "application/pdf",
                samplePdf(1024, "nonce-audit-canary"));
        Path object = newObjectAfter(before);

        byte[] stored = read(object);
        stored[0] ^= 0x01;
        Files.write(object, stored);

        mockMvc.perform(get("/api/files/{id}/content", fileId).session(session))
                .andExpect(status().isConflict());

        String reason = jdbcTemplate.queryForObject(
                "SELECT reason_code FROM audit_logs WHERE resource_id=? "
                        + "AND action='INTEGRITY_FAILURE' ORDER BY id DESC LIMIT 1",
                String.class, Long.toString(fileId));
        assertEquals("NONCE_MISMATCH", reason);
    }

    @Test
    void auditNeverContainsSecretsOrFileContent() throws Exception {
        String username = uniqueUsername("secret");
        String password = generatedPassword();
        String fileMarker = "AUDIT-FILE-CANARY";
        register(username, password);
        MockHttpSession userSession = login(username, password);
        upload(userSession, "secret.pdf", "application/pdf", samplePdf(512, fileMarker));
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", username,
                                "password", password + "x"))))
                .andExpect(status().isUnauthorized());

        MockHttpSession adminSession = adminSession();
        MvcResult result = mockMvc.perform(get("/api/admin/audit-logs").session(adminSession))
                .andExpect(status().isOk())
                .andReturn();
        String body = text(result.getResponse().getContentAsByteArray());

        assertFalse(body.contains(password), "audit response must not contain a plaintext password");
        assertFalse(body.contains(fileMarker), "audit response must not contain file content");
        assertFalse(body.contains("passwordHash"), "audit response must not contain password hashes");
        assertFalse(body.contains("JSESSIONID"), "audit response must not contain session ids");
        assertFalse(body.contains("SFS_MASTER_KEY"), "audit response must not contain key material");
    }
}
