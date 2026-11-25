package com.sfs.acceptance;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CR-002 / A1=A: unknown-path semantics.
 *
 * <ul>
 *   <li>non-API unknown path, authenticated -> 403 {@code 拒绝访问};</li>
 *   <li>non-API unknown path, anonymous -> 302 {@code /login};</li>
 *   <li>API unknown path, authenticated -> 404 JSON (unchanged).</li>
 * </ul>
 *
 * <p>No unknown-path response may contain object bytes, a storage path, an
 * original file name or a file id.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class UnknownPathAcceptanceTest extends AcceptanceTestSupport {

    @Test
    void authenticatedUnknownObjectPathIsForbiddenWithoutObjectBytes() throws Exception {
        String username = uniqueUsername("unknown");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        String objectPath = "/objects/" + randomHex(32);

        MvcResult result = mockMvc.perform(get(objectPath).session(session))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        String body = text(result.getResponse().getContentAsByteArray());
        assertEquals("{\"code\":\"FORBIDDEN\",\"message\":\"拒绝访问\"}", body);
        assertEquals(-1, body.indexOf("objects"), "the response must not echo the requested path");

        // Same default-deny rule for the other storage-looking alias in TC-R11.
        mockMvc.perform(get("/storage/" + randomHex(32)).session(session))
                .andExpect(status().isForbidden());
    }

    @Test
    void anonymousUnknownObjectPathRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/objects/" + randomHex(32)))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string(HttpHeaders.LOCATION, "/login"));

        mockMvc.perform(get("/storage/" + randomHex(32)))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string(HttpHeaders.LOCATION, "/login"));
    }

    @Test
    void authenticatedUnknownApiPathIs404Json() throws Exception {
        String username = uniqueUsername("api404");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        MvcResult result = mockMvc.perform(get("/api/no-such").session(session))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        assertEquals("{\"code\":\"NOT_FOUND\",\"message\":\"资源不存在\"}",
                text(result.getResponse().getContentAsByteArray()));
    }
}
