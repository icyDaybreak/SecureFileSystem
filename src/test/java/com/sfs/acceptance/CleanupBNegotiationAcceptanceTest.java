package com.sfs.acceptance;

import com.fasterxml.jackson.databind.JsonNode;
import com.sfs.controller.GlobalExceptionHandler;
import com.sfs.dto.ApiError;
import com.sfs.dto.ApiErrors;
import com.sfs.security.AuthenticatedUser;
import com.sfs.service.FileService;
import com.sfs.storage.ContentTypeDetector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P4-cleanup-B, B-01..B-11. Test-only: every assertion is new and lives in a
 * new file; no production class is touched.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CleanupBNegotiationAcceptanceTest extends CleanupBTestSupport {

    private static final String HINT =
            "支持 PDF / DOCX / TXT / PNG / JPG / JPEG / CSV / ZIP；单文件 ≤ 10 MB";
    private static final String ACCEPT =
            ".pdf,.docx,.txt,.png,.jpg,.jpeg,.csv,.zip";

    @Autowired
    private ContentTypeDetector contentTypeDetector;

    @Autowired
    private GlobalExceptionHandler globalExceptionHandler;

    @AfterEach
    void clearThreadSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // ------------------------------------------------------------------
    // B-01
    // ------------------------------------------------------------------

    @Test
    @DisplayName("B-01 单源一致性：提示/accept/检测器/10MB 上限/yml 容器参数")
    void b01SingleSourceConsistency() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        String template = Files.readString(root.resolve("src/main/resources/templates/files.html"));
        String yaml = Files.readString(root.resolve("src/main/resources/application.yml"));

        assertTrue(template.contains(HINT), "files.html hint must be the frozen sentence");
        assertTrue(template.contains("accept=\"" + ACCEPT + "\""),
                "files.html accept list must match the detector whitelist");
        assertTrue(yaml.contains("file-size-threshold: 10MB"), "10 MB is the single business limit");
        assertTrue(yaml.contains("max-file-size: 12MB"), "container file cap");
        assertTrue(yaml.contains("max-request-size: 13MB"), "container request cap");
        assertEquals(10L * 1024 * 1024, FileService.MAX_FILE_SIZE);

        // Eight whitelisted extensions, content-first, each detected.
        assertEquals("pdf", contentTypeDetector.detect("a.pdf", samplePdf(64, "b01")).extension());
        assertEquals("png", contentTypeDetector.detect("a.png",
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}).extension());
        assertEquals("jpg", contentTypeDetector.detect("a.jpg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}).extension());
        assertEquals("jpeg", contentTypeDetector.detect("a.jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}).extension());
        assertEquals("docx", contentTypeDetector.detect("a.docx", sampleDocx()).extension());
        assertEquals("zip", contentTypeDetector.detect("a.zip", sampleZip()).extension());
        assertEquals("txt", contentTypeDetector.detect("a.txt",
                "plain text".getBytes(StandardCharsets.UTF_8)).extension());
        assertEquals("csv", contentTypeDetector.detect("a.csv",
                "a,b\n1,2\n".getBytes(StandardCharsets.UTF_8)).extension());

        // Same eight samples through the API each produce 201.
        String username = uniqueUsername("b01");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        Map<String, byte[]> samples = new LinkedHashMap<>();
        samples.put("b01.pdf", samplePdf(64, "b01"));
        samples.put("b01.png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        samples.put("b01.jpg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
        samples.put("b01.jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
        samples.put("b01.docx", sampleDocx());
        samples.put("b01.zip", sampleZip());
        samples.put("b01.txt", "plain text".getBytes(StandardCharsets.UTF_8));
        samples.put("b01.csv", "a,b\n1,2\n".getBytes(StandardCharsets.UTF_8));
        for (Map.Entry<String, byte[]> sample : samples.entrySet()) {
            upload(session, sample.getKey(), "application/octet-stream", sample.getValue());
        }
    }

    // ------------------------------------------------------------------
    // B-03
    // ------------------------------------------------------------------

    @Test
    @DisplayName("B-03 页面 413 可达性（header token）+ OVERSIZE 审计恰好一次")
    void b03Page413ReachableWithHeaderToken() throws Exception {
        String username = uniqueUsername("b03");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        String token = csrfFromPage(session);
        int objectsBefore = objectFiles().size();

        mockMvc.perform(multipart("/files")
                        .file(new MockMultipartFile("file", "over.pdf",
                                "application/pdf", samplePdf(TEN_MB + 1, "b03")))
                        .header("X-CSRF-TOKEN", token)
                        .session(session)
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString(OVERSIZE)))
                .andExpect(content().string(containsString("返回文件列表")))
                .andExpect(content().string(containsString("/files")));
        assertEquals(objectsBefore, objectFiles().size());
        assertEquals(1, oversizeCount(username));
    }

    // ------------------------------------------------------------------
    // B-04
    // ------------------------------------------------------------------

    @Test
    @DisplayName("B-04 Accept 矩阵：403/404/409/413 × {浏览器式,*/*,application/json}")
    void b04AcceptMatrix() throws Exception {
        String alice = uniqueUsername("b04a");
        String alicePassword = generatedPassword();
        register(alice, alicePassword);
        MockHttpSession aliceSession = login(alice, alicePassword);

        String bob = uniqueUsername("b04b");
        String bobPassword = generatedPassword();
        register(bob, bobPassword);
        MockHttpSession bobSession = login(bob, bobPassword);

        // 403: bob reads alice's file.
        long forbiddenId = upload(aliceSession, "b04-403.pdf", "application/pdf",
                samplePdf(128, "b04-403"));
        for (MediaType accept : List.of(MediaType.TEXT_HTML, MediaType.ALL, MediaType.APPLICATION_JSON)) {
            var actions = mockMvc.perform(get("/api/files/{id}/content", forbiddenId)
                    .session(bobSession).accept(accept));
            if (MediaType.TEXT_HTML.equals(accept)) {
                actions.andExpect(status().isForbidden())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                        .andExpect(content().string(containsString(FORBIDDEN_FILE)))
                        .andExpect(content().string(not(containsString("\"code\""))));
            } else {
                actions.andExpect(status().isForbidden())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                        .andExpect(jsonPath("$.message").value(FORBIDDEN_FILE));
            }
        }

        // 404: alice reads her own deleted file.
        long deletedId = upload(aliceSession, "b04-404.pdf", "application/pdf",
                samplePdf(128, "b04-404"));
        mockMvc.perform(delete("/api/files/{id}", deletedId).session(aliceSession).with(csrf()))
                .andExpect(status().isNoContent());
        for (MediaType accept : List.of(MediaType.TEXT_HTML, MediaType.ALL, MediaType.APPLICATION_JSON)) {
            var actions = mockMvc.perform(get("/api/files/{id}/content", deletedId)
                    .session(aliceSession).accept(accept));
            if (MediaType.TEXT_HTML.equals(accept)) {
                actions.andExpect(status().isNotFound())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                        .andExpect(content().string(containsString(NOT_FOUND)));
            } else {
                actions.andExpect(status().isNotFound())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                        .andExpect(jsonPath("$.message").value(NOT_FOUND));
            }
        }

        // 409: every Accept variant renders the frozen integrity sentence.
        for (MediaType accept : List.of(MediaType.TEXT_HTML, MediaType.ALL, MediaType.APPLICATION_JSON)) {
            long id = upload(aliceSession, "b04-409.pdf", "application/pdf",
                    samplePdf(128, "b04-409"));
            Path object = objectPath(storageKey(id));
            byte[] stored = Files.readAllBytes(object);
            stored[stored.length - 1] ^= 0x01;
            Files.write(object, stored);

            var actions = mockMvc.perform(get("/api/files/{id}/content", id)
                    .session(aliceSession).accept(accept));
            if (MediaType.TEXT_HTML.equals(accept)) {
                actions.andExpect(status().isConflict())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                        .andExpect(content().string(containsString(INTEGRITY)))
                        .andExpect(content().string(not(containsString("INTEGRITY_FAILURE"))));
            } else {
                actions.andExpect(status().isConflict())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                        .andExpect(jsonPath("$.code").value("INTEGRITY_FAILURE"))
                        .andExpect(jsonPath("$.message").value(INTEGRITY));
            }
        }

        // 413: every Accept variant keeps the status; body follows negotiation.
        for (MediaType accept : List.of(MediaType.TEXT_HTML, MediaType.ALL, MediaType.APPLICATION_JSON)) {
            String path = MediaType.TEXT_HTML.equals(accept) ? "/files" : "/api/files";
            var actions = mockMvc.perform(multipart(path)
                    .file(new MockMultipartFile("file", "b04-over.pdf",
                            "application/pdf", samplePdf(TEN_MB + 1, "b04-over")))
                    .session(aliceSession).with(csrf()).accept(accept));
            if (MediaType.TEXT_HTML.equals(accept)) {
                actions.andExpect(status().isPayloadTooLarge())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                        .andExpect(content().string(containsString(OVERSIZE)));
            } else {
                actions.andExpect(status().isPayloadTooLarge())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                        .andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"))
                        .andExpect(jsonPath("$.message").value(OVERSIZE));
            }
        }
    }

    // ------------------------------------------------------------------
    // B-05
    // ------------------------------------------------------------------

    @Test
    @DisplayName("B-05 401/302 矩阵：匿名页面/API，浏览器式 302，JSON 401")
    void b05UnauthenticatedMatrix() throws Exception {
        mockMvc.perform(get("/files").accept(MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andExpect(content().string(""));
        mockMvc.perform(get("/files").accept(MediaType.ALL))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/files").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        mockMvc.perform(get("/api/files").accept(MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andExpect(content().string(""));
        mockMvc.perform(get("/api/files").accept(MediaType.ALL))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value(ApiErrors.UNAUTHENTICATED.message()));
        mockMvc.perform(get("/api/files").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        // A logged-in session that logs out behaves like an expired session.
        String username = uniqueUsername("b05");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        mockMvc.perform(post("/files/logout").session(session).with(csrf()))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/api/files").session(session).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mockMvc.perform(get("/api/files").session(session).accept(MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("B-05b 匿名超限三连：无 token / 10 MB+1 / 12 MB+1 均被拒且不落对象")
    void b05AnonymousOversizeTriad() throws Exception {
        Integer filesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM files", Integer.class);
        int objectsBefore = objectFiles().size();
        byte[][] payloads = {
                samplePdf(1024, "b05-no-token"),
                samplePdf(TEN_MB + 1, "b05-anon-over-10"),
                samplePdf(TWELVE_MB + 1, "b05-anon-over-12")
        };
        String[] markers = {"b05-no-token", "b05-anon-over-10", "b05-anon-over-12"};
        for (int i = 0; i < payloads.length; i++) {
            String boundary = "b05-anon-" + i;
            MvcResult result = mockMvc.perform(post("/files")
                            .contentType("multipart/form-data; boundary=" + boundary)
                            .content(rawMultipart(boundary, payloads[i], null))
                            .accept(MediaType.TEXT_HTML))
                    .andReturn();
            int status = result.getResponse().getStatus();
            assertTrue(status >= 300 && status < 500,
                    "anonymous payload " + i + " must be rejected, got " + status);
            assertFalse(result.getResponse().getContentAsString(StandardCharsets.UTF_8)
                            .contains(markers[i]),
                    "rejection must not echo plaintext " + i);
            assertEquals(objectsBefore, objectFiles().size(),
                    "anonymous payload " + i + " must not store an object");
            assertEquals(filesBefore, jdbc.queryForObject("SELECT COUNT(*) FROM files", Integer.class));
        }
    }

    // ------------------------------------------------------------------
    // B-06
    // ------------------------------------------------------------------

    @Test
    @DisplayName("B-06 错误页无泄漏：脚本/路径/SQL/异常类/超长 reason 只出白名单句")
    void b06ErrorPageLeakFree() throws Exception {
        String marker = "B06_LEAK_MARKER";
        List<String> payloads = List.of(
                "<script>alert('" + marker + "')</script>",
                "/srv/secret/" + marker + "/file.pdf",
                "SELECT * FROM users WHERE " + marker + "='1'",
                "java.sql.SQLException: " + marker,
                "A".repeat(20_000) + marker);
        for (String payload : payloads) {
            MvcResult result = mockMvc.perform(get("/error")
                            .requestAttr("jakarta.servlet.error.status_code", 403)
                            .requestAttr("jakarta.servlet.error.message", payload)
                            .accept(MediaType.TEXT_HTML))
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                    .andExpect(content().string(containsString(ApiErrors.FORBIDDEN.message())))
                    .andExpect(content().string(not(containsString(marker))))
                    .andExpect(content().string(not(containsString("<script"))))
                    .andExpect(content().string(not(containsString("SELECT"))))
                    .andExpect(content().string(not(containsString("SQLException"))))
                    .andExpect(content().string(not(containsString("/srv/secret"))))
                    .andReturn();
            String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertTrue(body.length() < 5000, "error page must not echo an oversized reason");
        }

        // The one safe sentence is still rendered verbatim when it is the reason.
        mockMvc.perform(get("/error")
                        .requestAttr("jakarta.servlet.error.status_code", 403)
                        .requestAttr("jakarta.servlet.error.message", FORBIDDEN_FILE)
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString(FORBIDDEN_FILE)));

        // 401 HTML is a redirect, never an error page carrying a reason.
        mockMvc.perform(get("/error")
                        .requestAttr("jakarta.servlet.error.status_code", 401)
                        .requestAttr("jakarta.servlet.error.message", "boom " + marker)
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andExpect(content().string(""));
    }

    // ------------------------------------------------------------------
    // B-07
    // ------------------------------------------------------------------

    @Test
    @DisplayName("B-07 页面/API 文案同源：403 与 404 同一冻结句")
    void b07PageAndApiShareTheSameMessages() throws Exception {
        String alice = uniqueUsername("b07a");
        String alicePassword = generatedPassword();
        register(alice, alicePassword);
        MockHttpSession aliceSession = login(alice, alicePassword);
        String bob = uniqueUsername("b07b");
        String bobPassword = generatedPassword();
        register(bob, bobPassword);
        MockHttpSession bobSession = login(bob, bobPassword);

        long id = upload(aliceSession, "b07.pdf", "application/pdf", samplePdf(128, "b07"));

        MvcResult page403 = mockMvc.perform(get("/files/{id}", id)
                        .session(bobSession).accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden())
                .andReturn();
        var page403Failure = (org.springframework.web.server.ResponseStatusException)
                page403.getResolvedException();
        assertNotNull(page403Failure);
        assertEquals(403, page403Failure.getStatusCode().value());
        assertEquals(FORBIDDEN_FILE, page403Failure.getReason());
        MvcResult api403 = mockMvc.perform(get("/api/files/{id}", id)
                        .session(bobSession).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(FORBIDDEN_FILE))
                .andReturn();
        assertEquals(FORBIDDEN_FILE, json(api403).get("message").asText());
        // MockMvc does not re-dispatch ResponseStatusException to /error, so the
        // page body is empty here; the resolved reason plus the real /error
        // rendering below prove the two surfaces share one frozen sentence.
        mockMvc.perform(get("/error")
                        .requestAttr("jakarta.servlet.error.status_code", 403)
                        .requestAttr("jakarta.servlet.error.message", page403Failure.getReason())
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString(FORBIDDEN_FILE)))
                .andExpect(content().string(containsString(json(api403).get("message").asText())));

        mockMvc.perform(delete("/api/files/{id}", id).session(aliceSession).with(csrf()))
                .andExpect(status().isNoContent());
        MvcResult page404 = mockMvc.perform(get("/files/{id}", id)
                        .session(aliceSession).accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound())
                .andReturn();
        var page404Failure = (org.springframework.web.server.ResponseStatusException)
                page404.getResolvedException();
        assertNotNull(page404Failure);
        assertEquals(404, page404Failure.getStatusCode().value());
        assertEquals(NOT_FOUND, page404Failure.getReason());
        MvcResult api404 = mockMvc.perform(get("/api/files/{id}", id)
                        .session(aliceSession).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(NOT_FOUND))
                .andReturn();
        assertEquals(NOT_FOUND, json(api404).get("message").asText());
        mockMvc.perform(get("/error")
                        .requestAttr("jakarta.servlet.error.status_code", 404)
                        .requestAttr("jakarta.servlet.error.message", page404Failure.getReason())
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString(NOT_FOUND)))
                .andExpect(content().string(containsString(json(api404).get("message").asText())));
    }

    // ------------------------------------------------------------------
    // B-08
    // ------------------------------------------------------------------

    @Test
    @DisplayName("B-08 范围守卫：src/main/pom/db/spec/uml 关键文件哈希全等")
    void b08ScopeGuard() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        Map<String, String> expected = loadManifest();
        Set<String> seen = new TreeSet<>();

        for (String dir : List.of("src/main", "db", "docs/uml")) {
            Path base = root.resolve(dir);
            try (Stream<Path> paths = Files.walk(base)) {
                for (Path path : paths.filter(Files::isRegularFile).toList()) {
                    String rel = root.relativize(path).toString().replace('\\', '/');
                    seen.add(rel);
                    assertEquals(expected.get(rel), sha256Hex(Files.readAllBytes(path)),
                            "forbidden path changed: " + rel);
                }
            }
        }
        for (String file : List.of("pom.xml", "docs/10-spec.md",
                "docs/20-eval-cases.md", "docs/00-intent.md")) {
            Path path = root.resolve(file);
            seen.add(file);
            assertEquals(expected.get(file), sha256Hex(Files.readAllBytes(path)),
                    "forbidden path changed: " + file);
        }
        assertEquals(new TreeSet<>(expected.keySet()), seen,
                "no file may be added under a forbidden path");
    }

    private static Map<String, String> loadManifest() throws Exception {
        Map<String, String> entries = new LinkedHashMap<>();
        try (var stream = CleanupBNegotiationAcceptanceTest.class.getClassLoader()
                .getResourceAsStream("P4-cleanup-B-scope-baseline.txt")) {
            assertNotNull(stream, "scope baseline resource is missing");
            for (String line : new String(stream.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (line.isBlank()) {
                    continue;
                }
                String[] parts = line.trim().split("\\s+", 2);
                assertEquals(2, parts.length, "bad manifest line: " + line);
                entries.put(parts[1], parts[0]);
            }
        }
        return entries;
    }

    // ------------------------------------------------------------------
    // B-09
    // ------------------------------------------------------------------

    @Test
    @DisplayName("B-09 篡改密文：浏览器式 409 HTML 与 API 409 JSON 成对")
    void b09TamperedObjectHasBoth409Shapes() throws Exception {
        String username = uniqueUsername("b09");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        long id = upload(session, "b09.pdf", "application/pdf", samplePdf(256, "b09"));
        Path object = objectPath(storageKey(id));
        byte[] stored = Files.readAllBytes(object);
        stored[stored.length - 1] ^= 0x01;
        Files.write(object, stored);

        mockMvc.perform(get("/api/files/{id}/content", id)
                        .session(session).accept(MediaType.TEXT_HTML))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString(INTEGRITY)))
                .andExpect(content().string(not(containsString("\"code\""))));

        mockMvc.perform(get("/api/files/{id}/content", id)
                        .session(session).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("INTEGRITY_FAILURE"))
                .andExpect(jsonPath("$.message").value(INTEGRITY));

        assertEquals("TAMPERED", deniedDownloadRows(username).get(0).get("reason_code"));
    }

    // ------------------------------------------------------------------
    // B-10
    // ------------------------------------------------------------------

    @Test
    @DisplayName("B-10 413 分支直测：HTML 413 + 恰好 1 条 OVERSIZE，guard 不双写")
    void b10UploadTooLargeWritesExactlyOneAudit() throws Exception {
        String username = uniqueUsername("b10");
        String password = generatedPassword();
        long userId = register(username, password);
        MockHttpSession session = login(username, password);
        clearAuditFor(username);
        authenticateInThisThread(new AuthenticatedUser(userId, username, "USER"));

        MaxUploadSizeExceededException exception = new MaxUploadSizeExceededException(TWELVE_MB);

        MockHttpServletRequest htmlRequest = new MockHttpServletRequest();
        htmlRequest.addHeader("Accept", "text/html");
        ResponseEntity<?> html = globalExceptionHandler.handleUploadTooLarge(exception, htmlRequest);
        assertEquals(413, html.getStatusCode().value());
        MediaType htmlType = html.getHeaders().getContentType();
        assertNotNull(htmlType);
        assertEquals("text", htmlType.getType());
        assertEquals("html", htmlType.getSubtype());
        String body = assertInstanceOf(String.class, html.getBody());
        assertTrue(body.contains(OVERSIZE));
        assertFalse(body.contains("PAYLOAD_TOO_LARGE"));
        assertFalse(body.contains("MaxUploadSizeExceededException"));
        assertEquals(1, oversizeCount(username), "the 413 handler writes exactly one row");

        clearAuditFor(username);
        MockHttpServletRequest jsonRequest = new MockHttpServletRequest();
        jsonRequest.addHeader("Accept", "application/json");
        ResponseEntity<?> json = globalExceptionHandler.handleUploadTooLarge(exception, jsonRequest);
        assertEquals(413, json.getStatusCode().value());
        MediaType jsonType = json.getHeaders().getContentType();
        assertNotNull(jsonType);
        assertEquals("application", jsonType.getType());
        assertEquals("json", jsonType.getSubtype());
        ApiError error = assertInstanceOf(ApiError.class, json.getBody());
        assertEquals("PAYLOAD_TOO_LARGE", error.code());
        assertEquals(OVERSIZE, error.message());
        assertEquals(1, oversizeCount(username));

        clearAuditFor(username);
        int objectsBefore = objectFiles().size();
        String boundary = "b10-boundary";
        String token = csrfFromPage(session);
        mockMvc.perform(post("/files")
                        .contentType("multipart/form-data; boundary=" + boundary)
                        .content(rawMultipart(boundary, samplePdf(TWELVE_MB + 1, "b10"), null))
                        .header("X-CSRF-TOKEN", token)
                        .session(session)
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString(OVERSIZE)));
        assertEquals(objectsBefore, objectFiles().size());
        assertEquals(1, oversizeCount(username),
                "a guard-rejected request must write once, not twice");
    }

}
