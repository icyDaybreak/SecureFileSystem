package com.sfs.acceptance;

import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P4-⑦-fix acceptance: upload guidance + rejection echo + Accept negotiation.
 *
 * <p>Only HTTP behaviour is asserted. The page hint must be the exact R-10
 * sentence, the {@code accept} attribute must list the eight extensions, a
 * rejected upload must show the server sentence on a still-usable list, and the
 * same forbidden download must answer HTML to a browser but JSON to a program.
 * Existing assertions are untouched.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class UploadHintAndErrorNegotiationAcceptanceTest extends AcceptanceTestSupport {

    private static final String HINT =
            "支持 PDF / DOCX / TXT / PNG / JPG / JPEG / CSV / ZIP；单文件 ≤ 10 MB";
    private static final String ACCEPT =
            "accept=\".pdf,.docx,.txt,.png,.jpg,.jpeg,.csv,.zip\"";

    @Test
    void filesPageShowsWhitelistHintAndAcceptAttribute() throws Exception {
        String username = uniqueUsername("hint");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        MvcResult result = mockMvc.perform(get("/files").session(session))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn();

        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains(HINT), "the upload area must state the 8 types and 10 MB exactly as R-10");
        assertTrue(html.contains(ACCEPT), "the file input must carry the eight-extension accept attribute");
    }

    @Test
    void rejectedUploadShowsServerReasonAndKeepsTheListUsable() throws Exception {
        String username = uniqueUsername("badext");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        mockMvc.perform(multipart("/files")
                        .file(new MockMultipartFile("file", "payload.exe",
                                "application/octet-stream", "MZ".getBytes(StandardCharsets.UTF_8)))
                        .session(session)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/files"));

        MvcResult page = mockMvc.perform(get("/files").session(session))
                .andExpect(status().isOk())
                .andReturn();
        String html = page.getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertTrue(html.contains("不支持的文件类型"),
                "the page must echo the server sentence, not invent a different one");
        assertTrue(html.contains("我的文件"), "the list page must still render after a rejected upload");
    }

    @Test
    void browserStyleForbiddenDownloadGetsHtmlErrorPage() throws Exception {
        long fileId = uploadOneFile();

        String intruder = uniqueUsername("intruder");
        String intruderPassword = generatedPassword();
        register(intruder, intruderPassword);
        MockHttpSession intruderSession = login(intruder, intruderPassword);

        MvcResult result = mockMvc.perform(get("/api/files/{id}/content", fileId)
                        .session(intruderSession)
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn();

        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains("文件不存在或无权访问"), "the HTML page must show the frozen ApiError sentence");
        assertTrue(html.contains("href=\"/files\""), "the HTML page must link back to the file list");
        assertTrue(html.contains("href=\"/login\""), "the HTML page must link back to login");
        assertFalse(html.contains("\"code\":\"FORBIDDEN\""), "a browser request must not receive the JSON body");
    }

    @Test
    void programmaticForbiddenDownloadStaysJson() throws Exception {
        long fileId = uploadOneFile();

        String intruder = uniqueUsername("jsonintruder");
        String intruderPassword = generatedPassword();
        register(intruder, intruderPassword);
        MockHttpSession intruderSession = login(intruder, intruderPassword);

        mockMvc.perform(get("/api/files/{id}/content", fileId)
                        .session(intruderSession)
                        .accept(MediaType.ALL))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("文件不存在或无权访问"));
    }

    @Test
    void anonymousBrowserApiRequestRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/api/files/1/content").accept(MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void anonymousProgrammaticApiRequestStaysJson401() throws Exception {
        mockMvc.perform(get("/api/files/1/content").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void errorPageShowsFrozenMessageAndReturnLinks() throws Exception {
        MvcResult result = mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 403)
                        .requestAttr(RequestDispatcher.ERROR_MESSAGE, "文件不存在或无权访问")
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn();

        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains("文件不存在或无权访问"), "the error page must print the frozen ApiError sentence");
        assertTrue(html.contains("href=\"/files\""), "the error page must offer the file-list link");
        assertTrue(html.contains("href=\"/login\""), "the error page must offer the login link");
        assertFalse(html.toLowerCase().contains("exception"), "the error page must not expose exception detail");
    }

    private long uploadOneFile() throws Exception {
        String owner = uniqueUsername("hintowner");
        String ownerPassword = generatedPassword();
        register(owner, ownerPassword);
        MockHttpSession ownerSession = login(owner, ownerPassword);
        return upload(ownerSession, "hint-owner.txt", "text/plain",
                "owner only".getBytes(StandardCharsets.UTF_8));
    }
}
