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

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P4-⑥ acceptance for R-07's missing admin entry point:
 * {@code PUT /api/admin/users/{id}/status}.
 *
 * <p>Only HTTP/DB behaviour is asserted: the response fields, the immediate
 * death of the target's old session, the disabled-login 401, the
 * {@code USER_STATUS_CHANGE} audit row and the anti-lockout 400s. No internal
 * class or method name is referenced.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminUserStatusAcceptanceTest extends AcceptanceTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void adminDisablesUserKillsOldSessionAndAuditsThenEnableAllowsLogin() throws Exception {
        String username = uniqueUsername("managed");
        String password = generatedPassword();
        long userId = register(username, password);
        MockHttpSession targetSession = login(username, password);
        MockHttpSession admin = adminSession();

        MvcResult disabled = changeStatus(admin, userId, "DISABLED");
        assertEquals(200, disabled.getResponse().getStatus());
        JsonNode body = json(disabled);
        assertEquals(userId, body.get("id").asLong());
        assertEquals(username, body.get("username").asText());
        assertEquals("DISABLED", body.get("status").asText());
        assertEquals("DISABLED", statusOf(userId));
        assertTrue(targetSession.isInvalid(),
                "the disabled user's live session must be invalidated immediately");

        // The old session is already dead: replaying it must not authenticate.
        mockMvc.perform(get("/api/auth/me").session(targetSession))
                .andExpect(status().isUnauthorized());

        // A disabled account cannot log in either.
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isUnauthorized());

        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT actor_name, action, resource_type, resource_id, result, reason_code "
                        + "FROM audit_logs WHERE action='USER_STATUS_CHANGE' AND resource_id=? "
                        + "ORDER BY id DESC LIMIT 1",
                Long.toString(userId));
        assertEquals(ADMIN_USERNAME, audit.get("actor_name"));
        assertEquals("USER_STATUS_CHANGE", audit.get("action"));
        assertEquals("USER", audit.get("resource_type"));
        assertEquals(Long.toString(userId), audit.get("resource_id"));
        assertEquals("SUCCESS", audit.get("result"));

        MvcResult enabled = changeStatus(admin, userId, "ACTIVE", true);
        assertEquals(200, enabled.getResponse().getStatus());
        assertEquals("ACTIVE", json(enabled).get("status").asText());
        assertEquals("ACTIVE", statusOf(userId));

        // Enable takes effect immediately: a fresh login works again.
        MockHttpSession fresh = login(username, password);
        mockMvc.perform(get("/api/auth/me").session(fresh))
                .andExpect(status().isOk());
    }

    @Test
    void normalUserCannotChangeAnotherAccountsStatus() throws Exception {
        String actorName = uniqueUsername("plain");
        String actorPassword = generatedPassword();
        register(actorName, actorPassword);
        MockHttpSession plain = login(actorName, actorPassword);

        String targetName = uniqueUsername("victim");
        String targetPassword = generatedPassword();
        long targetId = register(targetName, targetPassword);

        MvcResult denied = changeStatus(plain, targetId, "DISABLED");
        assertEquals(403, denied.getResponse().getStatus());
        JsonNode body = json(denied);
        assertEquals("FORBIDDEN", body.get("code").asText());
        assertEquals("拒绝访问", body.get("message").asText());
        assertEquals("ACTIVE", statusOf(targetId), "a 403 must not change the target row");

        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT actor_name, action, resource_type, resource_id, result, reason_code "
                        + "FROM audit_logs WHERE action='ACCESS_DENIED' AND actor_name=? "
                        + "ORDER BY id DESC LIMIT 1",
                actorName);
        assertEquals("ACCESS_DENIED", audit.get("action"));
        assertEquals("USER", audit.get("resource_type"));
        assertEquals(Long.toString(targetId), audit.get("resource_id"));
        assertEquals("DENIED", audit.get("result"));
        assertEquals("ROLE_DENIED", audit.get("reason_code"));
    }

    @Test
    void adminCannotDisableSelfEvenWhenItIsTheLastActiveAdmin() throws Exception {
        String username = uniqueUsername("lastadmin");
        String password = generatedPassword();
        long userId = register(username, password);
        jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", userId);
        MockHttpSession admin = login(username, password);

        // Ordinary self-disable: rejected with the frozen §3.8.2 message.
        MvcResult self = changeStatus(admin, userId, "DISABLED");
        assertEquals(400, self.getResponse().getStatus());
        assertEquals("VALIDATION_ERROR", json(self).get("code").asText());
        assertEquals("不能禁用当前管理员账户", json(self).get("message").asText());
        assertEquals("ACTIVE", statusOf(userId));
        mockMvc.perform(get("/api/auth/me").session(admin))
                .andExpect(status().isOk());

        Map<String, Object> failureAudit = jdbcTemplate.queryForMap(
                "SELECT actor_name, action, resource_type, resource_id, result, reason_code "
                        + "FROM audit_logs WHERE action='USER_STATUS_CHANGE' AND result='FAILURE' "
                        + "AND resource_id=? ORDER BY id DESC LIMIT 1",
                Long.toString(userId));
        assertEquals(username, failureAudit.get("actor_name"));
        assertEquals("USER_STATUS_CHANGE", failureAudit.get("action"));
        assertEquals("USER", failureAudit.get("resource_type"));
        assertEquals(Long.toString(userId), failureAudit.get("resource_id"));
        assertEquals("FAILURE", failureAudit.get("result"));

        // Isolate this admin as the only ACTIVE ADMIN, then try again: the
        // last-admin guard must also answer 400 and leave the account usable.
        List<Map<String, Object>> otherAdmins = jdbcTemplate.queryForList(
                "SELECT id, status FROM users WHERE role = 'ADMIN' AND id <> ?", userId);
        try {
            jdbcTemplate.update(
                    "UPDATE users SET status = 'DISABLED' WHERE role = 'ADMIN' AND id <> ?", userId);
            jdbcTemplate.update("UPDATE users SET status = 'ACTIVE' WHERE id = ?", userId);
            Long activeAdmins = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM users WHERE role = 'ADMIN' AND status = 'ACTIVE'",
                    Long.class);
            assertNotNull(activeAdmins);
            assertEquals(1L, activeAdmins.longValue(),
                    "test precondition: the caller must be the last ACTIVE ADMIN");

            MvcResult last = changeStatus(admin, userId, "DISABLED");
            assertEquals(400, last.getResponse().getStatus());
            assertEquals("VALIDATION_ERROR", json(last).get("code").asText());
            assertEquals("不能禁用当前管理员账户", json(last).get("message").asText());
            assertEquals("ACTIVE", statusOf(userId),
                    "the last active admin must remain ACTIVE (no lockout)");
            assertFalse(admin.isInvalid(), "a rejected self-disable must not kill the caller's session");
            mockMvc.perform(get("/api/auth/me").session(admin))
                    .andExpect(status().isOk());

            Long failureRows = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM audit_logs WHERE action='USER_STATUS_CHANGE' "
                            + "AND result='FAILURE' AND resource_id=?",
                    Long.class, Long.toString(userId));
            assertNotNull(failureRows);
            assertTrue(failureRows.longValue() >= 2,
                    "both rejected attempts must be audited as USER_STATUS_CHANGE/FAILURE");
        } finally {
            for (Map<String, Object> row : otherAdmins) {
                jdbcTemplate.update("UPDATE users SET status = ? WHERE id = ?",
                        row.get("status"), row.get("id"));
            }
        }
    }

    private MvcResult changeStatus(MockHttpSession session, long userId, String status)
            throws Exception {
        return changeStatus(session, userId, status, false);
    }

    private MvcResult changeStatus(MockHttpSession session, long userId, String status, boolean viaPatch)
            throws Exception {
        var request = viaPatch
                ? patch("/api/admin/users/{id}/status", userId)
                : put("/api/admin/users/{id}/status", userId);
        return mockMvc.perform(request
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("status", status))))
                .andReturn();
    }

    private String statusOf(long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM users WHERE id = ?", String.class, userId);
    }
}
