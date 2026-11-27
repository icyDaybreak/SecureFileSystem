package com.sfs.acceptance;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P4-cleanup-A acceptance: browser oversize 413 + OVERSIZE audit + guard.
 *
 * <p>CR-003 raises the container caps (12 MB file / 13 MB request) so the
 * multipart {@code _csrf} field can be read; the 10 MB business limit then
 * answers 413. A request above 12 MB, or a chunked one with no length, is
 * rejected by the guard before parsing. The API keeps its frozen JSON body.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class UploadSizeGuardAcceptanceTest extends AcceptanceTestSupport {

    private static final int TEN_MB = 10 * 1024 * 1024;
    private static final int TWELVE_MB = 12 * 1024 * 1024;
    private static final String OVERSIZE_MESSAGE = "文件超过 10 MB 限制";
    private static final String BOUNDARY = "sfs-cleanup-a-boundary";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * The browser shape: Accept text/html and the hidden {@code _csrf} field.
     * 10 MB + 1 now passes the container/CSRF checks and is rejected by the
     * application-layer 10 MB limit as a real 413 HTML page.
     */
    @Test
    void browserTenMegabytePlusOneGetsHtml413AndOversizeAudit() throws Exception {
        String username = uniqueUsername("overpage");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        MvcResult result = mockMvc.perform(multipart("/files")
                        .file(new MockMultipartFile("file", "ten-plus-one.pdf",
                                "application/pdf", samplePdf(TEN_MB + 1, "cleanup-a-page")))
                        .session(session)
                        .with(csrf())
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn();

        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains(OVERSIZE_MESSAGE),
                "the browser must see the frozen 413 sentence, not a CSRF JSON body");
        assertFalse(html.contains("\"code\":\"PAYLOAD_TOO_LARGE\""),
                "a browser request must not receive the JSON body");
        assertFalse(html.contains("\"code\":\"FORBIDDEN\""),
                "the browser path must no longer be answered by CSRF");

        Map<String, Object> audit = singleOversizeAudit(username);
        assertEquals("FILE_UPLOAD", audit.get("action"));
        assertEquals("DENIED", audit.get("result"));
        assertEquals("OVERSIZE", audit.get("reason_code"));
        assertEquals("FILE", audit.get("resource_type"));
        assertNotNull(audit.get("source_ip"));
        assertTrue(objectFiles().isEmpty(), "a rejected upload must not create a stored object");
    }

    /**
     * 14 MB is above the 12 MB container file cap and guard threshold. The
     * guard must answer 413 before multipart parsing, so no handler (and no
     * service) runs.
     */
    @Test
    void fourteenMegabyteBrowserUploadIsRejectedByGuardBeforeParsing() throws Exception {
        String username = uniqueUsername("guardpage");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        MvcResult result = mockMvc.perform(post("/files")
                        .session(session)
                        .contentType("multipart/form-data; boundary=" + BOUNDARY)
                        .content(multipartBody(14 * 1024 * 1024))
                        .with(csrf())
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn();

        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains(OVERSIZE_MESSAGE),
                "the guard must return the same frozen 413 sentence to a browser");
        assertFalse(html.contains("\"code\":\"PAYLOAD_TOO_LARGE\""),
                "a browser request must not receive the JSON body");

        Map<String, Object> audit = singleOversizeAudit(username);
        assertEquals("FILE_UPLOAD", audit.get("action"));
        assertEquals("DENIED", audit.get("result"));
        assertEquals("OVERSIZE", audit.get("reason_code"));
        assertTrue(objectFiles().isEmpty(), "the guard rejects before any object can be created");
    }

    /**
     * F1 regression: 12 MB + 1 (12,582,913 bytes) sits above the container
     * file cap but below the old 13 MB guard threshold. With the guard at
     * 12 MB the browser request is answered 413 HTML before CSRF parses the
     * body; the old threshold let the container fail mid-parse, so CSRF
     * answered 403 JSON and no OVERSIZE row was written.
     */
    @Test
    void browserTwelveMegabytePlusOneGetsHtml413BeforeCsrf() throws Exception {
        String username = uniqueUsername("deadzone");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        byte[] body = multipartBodyWithCsrf(TWELVE_MB + 1);
        assertTrue(body.length > TWELVE_MB && body.length < 13 * 1024 * 1024,
                "12 MB + 1 must sit in the old 12–13 MB dead zone");

        // Deliberately no csrf() post-processor: the guard must reject before
        // CSRF validation. If the threshold regresses above 12 MB, this
        // request would get a 403 JSON and the test would fail.
        MvcResult result = mockMvc.perform(post("/files")
                        .session(session)
                        .contentType("multipart/form-data; boundary=" + BOUNDARY)
                        .content(body)
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn();

        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains(OVERSIZE_MESSAGE),
                "the guard must answer the frozen 413 sentence, not a CSRF JSON body");
        assertFalse(html.contains("\"code\":\"FORBIDDEN\""),
                "12 MB + 1 must no longer be answered by CSRF");

        Map<String, Object> audit = singleOversizeAudit(username);
        assertEquals("FILE_UPLOAD", audit.get("action"));
        assertEquals("DENIED", audit.get("result"));
        assertEquals("OVERSIZE", audit.get("reason_code"));
        assertEquals("FILE", audit.get("resource_type"));
        assertTrue(objectFiles().isEmpty(), "the guard rejects before any object can be created");
    }

    /** The programmatic API keeps the exact §3.2 JSON body for 10 MB + 1. */
    @Test
    void apiTenMegabytePlusOneStaysJson413() throws Exception {
        String username = uniqueUsername("apisize");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);

        mockMvc.perform(multipart("/api/files")
                        .file(new MockMultipartFile("file", "ten-plus-one.pdf",
                                "application/pdf", samplePdf(TEN_MB + 1, "cleanup-a-api")))
                        .session(session)
                        .with(csrf())
                        .accept(MediaType.ALL))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"))
                .andExpect(jsonPath("$.message").value(OVERSIZE_MESSAGE));
    }

    private Map<String, Object> singleOversizeAudit(String username) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT actor_name, action, resource_type, result, reason_code, source_ip "
                        + "FROM audit_logs WHERE action='FILE_UPLOAD' AND result='DENIED' "
                        + "AND reason_code='OVERSIZE' AND actor_name=? ORDER BY id",
                username);
        assertEquals(1, rows.size(),
                "one 413 must leave exactly one FILE_UPLOAD/DENIED/OVERSIZE audit row");
        return rows.get(0);
    }

    private static byte[] multipartBody(int fileBytes) {
        byte[] head = ("--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"fourteen.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[head.length + fileBytes + tail.length];
        System.arraycopy(head, 0, body, 0, head.length);
        Arrays.fill(body, head.length, head.length + fileBytes, (byte) 'A');
        System.arraycopy(tail, 0, body, head.length + fileBytes, tail.length);
        return body;
    }

    /** Raw multipart body with the hidden {@code _csrf} field a browser sends. */
    private static byte[] multipartBodyWithCsrf(int fileBytes) {
        byte[] csrf = ("--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"_csrf\"\r\n\r\n"
                + "csrf-token-in-body\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] head = ("--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"twelve-plus-one.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[csrf.length + head.length + fileBytes + tail.length];
        System.arraycopy(csrf, 0, body, 0, csrf.length);
        System.arraycopy(head, 0, body, csrf.length, head.length);
        Arrays.fill(body, csrf.length + head.length,
                csrf.length + head.length + fileBytes, (byte) 'A');
        System.arraycopy(tail, 0, body, csrf.length + head.length + fileBytes, tail.length);
        return body;
    }
}
