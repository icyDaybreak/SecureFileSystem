package com.sfs.acceptance;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * R-07: a disabled account is rejected on the very next request and all of its
 * sessions are cleaned up.
 *
 * <p>The card scope is the enforcement (per-request {@code users.status} check),
 * not the admin status endpoint (which belongs to the management card). The test
 * therefore flips the column through the real datasource, exactly as the admin
 * operation would, and then observes only HTTP/session behaviour.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class UserStatusAcceptanceTest extends AcceptanceTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void disabledAccountIsRejectedOnNextRequestAndSessionIsCleared() throws Exception {
        String username = uniqueUsername("status");
        String password = generatedPassword();
        long userId = register(username, password);
        MockHttpSession session = login(username, password);

        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk());

        jdbcTemplate.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", userId);

        MvcResult disabled = mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isUnauthorized())
                .andReturn();
        assertEquals("{\"code\":\"UNAUTHENTICATED\",\"message\":\"未登录或会话已失效\"}",
                text(disabled.getResponse().getContentAsByteArray()));
        assertTrue(session.isInvalid(), "R-07: disabling an account must invalidate its sessions");

        // Disabled login is a plain 401, indistinguishable from bad credentials.
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isUnauthorized());

        jdbcTemplate.update("UPDATE users SET status = 'ACTIVE' WHERE id = ?", userId);

        // The old session was cleared; a fresh login is needed and now succeeds.
        MockHttpSession fresh = login(username, password);
        mockMvc.perform(get("/api/auth/me").session(fresh))
                .andExpect(status().isOk());
    }
}
