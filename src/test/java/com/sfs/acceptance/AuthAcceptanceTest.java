package com.sfs.acceptance;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P2 red skeleton for R-01, R-02, R-04, R-05, R-06 and R-08.
 *
 * <p>Every test expects successful HTTP behaviour. With no controllers yet the
 * real response is 404 (or 401 once Spring Security is wired in P3/P4), so all
 * tests are expected to fail now and turn green module by module.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthAcceptanceTest extends AcceptanceTestSupport {

    @Test
    void registerThenLoginAndSeeOwnFiles() throws Exception {
        String username = uniqueUsername("reg");
        String password = generatedPassword();

        register(username, password);
        MockHttpSession session = login(username, password);

        mockMvc.perform(get("/api/files").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    void registerRejectsInvalidInput() throws Exception {
        String username = uniqueUsername("valid");
        String password = generatedPassword();
        register(username, password);

        assertRegistrationRejected(username, generatedPassword());
        assertRegistrationRejected(uniqueUsername("short"), "Aa12345");
        assertRegistrationRejected(uniqueUsername("digits"), "12345678");
        assertRegistrationRejected("abc", generatedPassword());
        assertRegistrationRejected("ab cd", generatedPassword());
    }

    @Test
    void loginFailureIsIndistinguishableFromMissingAccount() throws Exception {
        String username = uniqueUsername("auth");
        String password = generatedPassword();
        register(username, password);

        MvcResult wrongPassword = mockMvc.perform(loginRequest(username, password + "x"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        MvcResult missingAccount = mockMvc.perform(loginRequest(uniqueUsername("ghost"), password))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertArrayEquals(wrongPassword.getResponse().getContentAsByteArray(),
                missingAccount.getResponse().getContentAsByteArray(),
                "wrong password and missing account must be byte-identical");
    }

    @Test
    void sixthFailedLoginIsLocked() throws Exception {
        String username = uniqueUsername("lock");
        String password = generatedPassword();
        register(username, password);

        for (int attempt = 1; attempt <= 5; attempt++) {
            mockMvc.perform(loginRequest(username, password + attempt))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(loginRequest(username, password))
                .andExpect(status().isTooManyRequests());
        mockMvc.perform(loginRequest(username, password))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void logoutInvalidatesSession() throws Exception {
        String username = uniqueUsername("logout");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        mockMvc.perform(post("/api/auth/logout").session(session).with(csrf()))
                .andExpect(status().isNoContent());

        assertTrue(session.isInvalid(), "logout must invalidate the server-side session");
        mockMvc.perform(get("/api/files"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void passwordChangeInvalidatesAllOldSessions() throws Exception {
        String username = uniqueUsername("passwd");
        String password = generatedPassword();
        String newPassword = generatedPassword();
        register(username, password);
        MockHttpSession firstSession = login(username, password);
        MockHttpSession secondSession = login(username, password);

        mockMvc.perform(passwordRequest(firstSession, password + "x", newPassword))
                .andExpect(status().isBadRequest());

        login(username, password);

        mockMvc.perform(passwordRequest(firstSession, password, newPassword))
                .andExpect(status().isNoContent());

        assertTrue(firstSession.isInvalid(), "password change must invalidate the current session");
        assertTrue(secondSession.isInvalid(), "password change must invalidate other sessions");

        mockMvc.perform(loginRequest(username, password))
                .andExpect(status().isUnauthorized());
        login(username, newPassword);
    }

    private MockHttpServletRequestBuilder loginRequest(String username, String password) throws Exception {
        return post("/api/auth/login")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsBytes(Map.of(
                        "username", username,
                        "password", password)));
    }

    private MockHttpServletRequestBuilder passwordRequest(MockHttpSession session, String oldPassword,
                                                          String newPassword) throws Exception {
        return put("/api/auth/password")
                .session(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsBytes(Map.of(
                        "oldPassword", oldPassword,
                        "newPassword", newPassword)));
    }

    private void assertRegistrationRejected(String username, String password) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isBadRequest());
    }
}
