package com.sfs.acceptance;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P4-⑦ page-layer acceptance: the pages a browser must reach for the P8 demo,
 * the CSRF hidden field, the 302/403 boundaries and the S-03 escaping evidence.
 *
 * <p>Only HTTP behaviour is asserted; no page template or controller internals
 * are referenced. Existing test assertions are untouched.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class PageAcceptanceTest extends AcceptanceTestSupport {

    @Test
    void loginPageRendersFormAndCsrfHiddenField() throws Exception {
        MvcResult result = mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn();

        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains("<form"), "login page must contain a form");
        assertTrue(html.contains("name=\"_csrf\""),
                "the form must receive Spring Security's CSRF hidden field");
        assertTrue(html.contains("action=\"/login\""), "the form must post to /login");
    }

    @Test
    void registerPageRendersForm() throws Exception {
        mockMvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("action=\"/register\"")));
    }

    @Test
    void unauthenticatedFilesPageRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/files"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void normalUserGetsHtml403OnAdminAuditPage() throws Exception {
        String username = uniqueUsername("pageuser");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        mockMvc.perform(get("/admin/audit").session(session))
                .andExpect(status().isForbidden());
    }

    /**
     * F-1 regression: the role check must run before page-parameter parsing, so
     * a normal user never receives 400 for a malformed {@code page} on an admin
     * route. Valid-page and audit-route cases are asserted in the same test.
     */
    @Test
    void normalUserGets403BeforePageValidationOnAdminPages() throws Exception {
        String username = uniqueUsername("pageorder");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        mockMvc.perform(get("/admin/users?page=abc").session(session))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/users").session(session))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/audit?page=abc").session(session))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminUsersPageListsAccountsWithDisableAction() throws Exception {
        String username = uniqueUsername("listed");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession admin = adminSession();

        mockMvc.perform(get("/admin/users").session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("禁用")));
    }

    @Test
    void adminUsersApiReturnsPublicFieldsOnly() throws Exception {
        MockHttpSession admin = adminSession();
        mockMvc.perform(get("/api/admin/users").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items[0].username").exists())
                .andExpect(jsonPath("$.items[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$.items[0].failedAttempts").doesNotExist())
                .andExpect(jsonPath("$.items[0].lockedUntil").doesNotExist());
    }

    @Test
    void maliciousFileNameIsEscapedOnTheListPage() throws Exception {
        String username = uniqueUsername("xss");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        String payload = "<img src=x onerror=alert(1)>.txt";
        upload(session, payload, "text/plain", "hello".getBytes(StandardCharsets.UTF_8));

        MvcResult result = mockMvc.perform(get("/files").session(session))
                .andExpect(status().isOk())
                .andReturn();
        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertTrue(html.contains("&lt;img src=x onerror=alert(1)&gt;"),
                "th:text must render the payload as escaped text");
        assertFalse(html.contains("<img src=x"),
                "the raw tag must never appear in the rendered page");
    }

    @Test
    void loginFormPostCreatesSessionAndRedirectsToFiles() throws Exception {
        String username = uniqueUsername("form");
        String password = generatedPassword();
        register(username, password);

        MvcResult loginPage = mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) loginPage.getRequest().getSession(false);

        mockMvc.perform(post("/login")
                        .session(session)
                        .with(csrf())
                        .param("username", username)
                        .param("password", password))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/files"));
    }
}
