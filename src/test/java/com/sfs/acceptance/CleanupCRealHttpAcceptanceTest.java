package com.sfs.acceptance;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.io.ByteArrayOutputStream;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P4-cleanup-B, C-06: the 10 MB boundary over a real servlet container
 * (MockMvc never executes the container's multipart limits).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class CleanupCRealHttpAcceptanceTest extends CleanupBTestSupport {

    @LocalServerPort
    private int port;

    private HttpClient client;

    @BeforeEach
    void newHttpClient() {
        CookieManager cookies = new CookieManager();
        client = HttpClient.newBuilder()
                .cookieHandler(cookies)
                .connectTimeout(Duration.ofSeconds(20))
                .build();
    }

    @Test
    @DisplayName("C-06 真实 10 MB 边界（RANDOM_PORT）：10MB 上传/下载成功，+1 → 413，无明文残留")
    void c06RealTenMegabyteBoundary() throws Exception {
        String username = uniqueUsername("c06");
        String password = generatedPassword();

        String csrf = fetchCsrf();
        HttpResponse<String> register = postJson("/api/auth/register",
                Map.of("username", username, "password", password), csrf);
        assertEquals(201, register.statusCode(), register.body());

        csrf = fetchCsrf();
        HttpResponse<String> login = postJson("/api/auth/login",
                Map.of("username", username, "password", password), csrf);
        assertEquals(200, login.statusCode(), login.body());

        // A real login rotates the session; the CSRF token must be re-read.
        csrf = fetchCsrf();
        byte[] exact = samplePdf(TEN_MB, "c06-exact-10mb");
        HttpResponse<byte[]> upload = upload(exact, csrf);
        assertEquals(201, upload.statusCode(), new String(upload.body(), StandardCharsets.UTF_8));
        long fileId = objectMapper.readTree(upload.body()).get("id").asLong();

        HttpResponse<byte[]> download = client.send(HttpRequest.newBuilder(
                                URI.create(base() + "/api/files/" + fileId + "/content"))
                        .timeout(Duration.ofMinutes(2))
                        .GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, download.statusCode());
        assertArrayEquals(exact, download.body(), "real HTTP download must round-trip 10 MB exactly");

        HttpResponse<byte[]> over = upload(samplePdf(TEN_MB + 1, "c06-over-10mb"), csrf);
        assertEquals(413, over.statusCode());
        JsonNode error = objectMapper.readTree(over.body());
        assertEquals("PAYLOAD_TOO_LARGE", error.get("code").asText());
        assertEquals(OVERSIZE, error.get("message").asText());
        assertFalse(new String(over.body(), StandardCharsets.UTF_8).contains("c06-over-10mb"));

        assertEquals(1, objectFiles().size(), "only the exact 10 MB object exists");
        Path tmp = STORAGE_ROOT.resolve("tmp");
        if (Files.exists(tmp)) {
            try (Stream<Path> entries = Files.list(tmp)) {
                assertEquals(0, entries.count(), "no plaintext temp file may remain");
            }
        }
    }

    @Test
    @DisplayName("B-07 真实页面 403 HTML：跨用户详情页与 API 同句，不泄露 JSON/路径")
    void b07RealPageForbiddenHtml() throws Exception {
        String alice = uniqueUsername("b07a");
        String password = generatedPassword();
        String csrf = fetchCsrf();
        assertEquals(201, postJson("/api/auth/register",
                Map.of("username", alice, "password", password), csrf).statusCode());
        csrf = fetchCsrf();
        assertEquals(200, postJson("/api/auth/login",
                Map.of("username", alice, "password", password), csrf).statusCode());
        csrf = fetchCsrf();
        HttpResponse<byte[]> upload = upload(samplePdf(1024, "b07-alice"), csrf);
        assertEquals(201, upload.statusCode(), text(upload.body()));
        long fileId = objectMapper.readTree(upload.body()).get("id").asLong();
        String key = storageKey(fileId);

        // A separate cookie jar is the browser-shaped "bob" session.
        newHttpClient();
        String bob = uniqueUsername("b07b");
        csrf = fetchCsrf();
        assertEquals(201, postJson("/api/auth/register",
                Map.of("username", bob, "password", password), csrf).statusCode());
        csrf = fetchCsrf();
        assertEquals(200, postJson("/api/auth/login",
                Map.of("username", bob, "password", password), csrf).statusCode());

        HttpResponse<String> page = client.send(HttpRequest.newBuilder(
                                URI.create(base() + "/files/" + fileId))
                        .timeout(Duration.ofSeconds(20))
                        .header("Accept", "text/html")
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(403, page.statusCode(), page.body());
        assertTrue(page.headers().firstValue("Content-Type").orElse("").contains("text/html"));
        assertTrue(page.body().contains(FORBIDDEN_FILE), "the real page must render the frozen sentence");
        assertFalse(page.body().contains("\"code\""), "the HTML page must not expose the JSON code");
        assertFalse(page.body().contains(key), "the page must not expose the storage key");

        HttpResponse<String> api = client.send(HttpRequest.newBuilder(
                                URI.create(base() + "/api/files/" + fileId + "/content"))
                        .timeout(Duration.ofSeconds(20))
                        .header("Accept", "application/json")
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(403, api.statusCode(), api.body());
        assertEquals("FORBIDDEN", objectMapper.readTree(api.body()).get("code").asText());
        assertEquals(FORBIDDEN_FILE, objectMapper.readTree(api.body()).get("message").asText());
        assertFalse(api.body().contains(key));
    }

    @Test
    @DisplayName("B-02 10 MB 边界 + 真实表单形状（页面隐藏域 _csrf，RANDOM_PORT）")
    void b02RealFormShapeTenMegabyteBoundary() throws Exception {
        String username = uniqueUsername("b02r");
        String password = generatedPassword();

        String csrf = fetchCsrf();
        HttpResponse<String> register = postJson("/api/auth/register",
                Map.of("username", username, "password", password), csrf);
        assertEquals(201, register.statusCode(), register.body());

        csrf = fetchCsrf();
        HttpResponse<String> login = postJson("/api/auth/login",
                Map.of("username", username, "password", password), csrf);
        assertEquals(200, login.statusCode(), login.body());

        // The page token must come from the rendered form, not from the API
        // endpoint: this is the browser shape the card asks for.
        String pageToken = fetchPageCsrf();
        int objectsBefore = objectFiles().size();

        String boundary = "----sfs-b02-" + randomHex(8);
        HttpResponse<byte[]> exact = postPageMultipart(boundary,
                rawMultipart(boundary, samplePdf(TEN_MB, "b02-real-exact"), pageToken));
        assertEquals(302, exact.statusCode(), text(exact.body()));
        assertTrue(exact.headers().firstValue("Location").orElse("").endsWith("/files"),
                "redirect target must be the file list");
        assertEquals(objectsBefore + 1, objectFiles().size(),
                "10,485,760 bytes with the hidden _csrf field is accepted");

        boundary = "----sfs-b02-" + randomHex(8);
        HttpResponse<byte[]> over = postPageMultipart(boundary,
                rawMultipart(boundary, samplePdf(TEN_MB + 1, "b02-real-over"), pageToken));
        assertEquals(413, over.statusCode(), text(over.body()));
        assertTrue(over.headers().firstValue("Content-Type").orElse("").contains("text/html"));
        String body = text(over.body());
        assertTrue(body.contains(OVERSIZE), "413 page must use the frozen sentence");
        assertFalse(body.contains("PAYLOAD_TOO_LARGE"), "HTML page must not expose the JSON code");
        assertFalse(body.contains("b02-real-over"), "the error page must not echo the plaintext");
        assertEquals(objectsBefore + 1, objectFiles().size(),
                "10,485,761 bytes with the hidden _csrf field stores no object");
        assertEquals(1, oversizeCount(username), "exactly one OVERSIZE audit row");
    }

    @Test
    @DisplayName("B-11 变异靶：guard 阈值 12MB 时 12,582,913 B 必须 413，且不落对象")
    void b11GuardThresholdMutationTarget() throws Exception {
        String username = uniqueUsername("b11m");
        String password = generatedPassword();

        String csrf = fetchCsrf();
        HttpResponse<String> register = postJson("/api/auth/register",
                Map.of("username", username, "password", password), csrf);
        assertEquals(201, register.statusCode(), register.body());

        csrf = fetchCsrf();
        HttpResponse<String> login = postJson("/api/auth/login",
                Map.of("username", username, "password", password), csrf);
        assertEquals(200, login.statusCode(), login.body());

        String pageToken = fetchPageCsrf();
        int objectsBefore = objectFiles().size();
        Integer filesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM files", Integer.class);

        String boundary = "----sfs-b11-mutation";
        byte[] body = mutationMultipart(boundary,
                samplePdf(TEN_MB, "b11-mutation"), pageToken, TWELVE_MB + 1);
        HttpResponse<byte[]> response = postPageMultipart(boundary, body);
        assertEquals(413, response.statusCode(), text(response.body()));
        assertTrue(response.headers().firstValue("Content-Type").orElse("").contains("text/html"));
        assertTrue(text(response.body()).contains(OVERSIZE));

        assertEquals(objectsBefore, objectFiles().size(),
                "12,582,913 bytes must be rejected before the 10 MB file is stored");
        assertEquals(filesBefore, jdbc.queryForObject("SELECT COUNT(*) FROM files", Integer.class));
        assertEquals(1, oversizeCount(username), "the guard writes one OVERSIZE row");
    }

    private String base() {
        return "http://127.0.0.1:" + port;
    }

    private String fetchPageCsrf() throws Exception {
        HttpResponse<String> page = client.send(HttpRequest.newBuilder(
                                URI.create(base() + "/files"))
                        .timeout(Duration.ofSeconds(20))
                        .header("Accept", "text/html")
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, page.statusCode(), page.body());
        Matcher matcher = Pattern.compile(
                "<input[^>]*name=\"_csrf\"[^>]*value=\"([^\"]+)\"").matcher(page.body());
        if (!matcher.find()) {
            matcher = Pattern.compile(
                    "<input[^>]*value=\"([^\"]+)\"[^>]*name=\"_csrf\"").matcher(page.body());
        }
        assertTrue(matcher.find(), "the rendered upload form must contain the hidden _csrf field");
        return matcher.group(1);
    }

    private HttpResponse<byte[]> postPageMultipart(String boundary, byte[] body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(base() + "/files"))
                .timeout(Duration.ofMinutes(2))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Accept", "text/html")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
    }

    /**
     * A browser-shaped body whose total length is exactly {@code target}. The
     * file part is 10 MB (accepted by the service), so raising the guard
     * threshold from 12 MB to 13 MB lets it through and the test turns red.
     */
    private static byte[] mutationMultipart(String boundary, byte[] file, String csrf, int target) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, "--" + boundary + "\r\n");
        write(out, "Content-Disposition: form-data; name=\"_csrf\"\r\n\r\n");
        write(out, csrf);
        write(out, "\r\n--" + boundary + "\r\n");
        write(out, "Content-Disposition: form-data; name=\"file\"; filename=\"mutation.pdf\"\r\n");
        write(out, "Content-Type: application/pdf\r\n\r\n");
        out.writeBytes(file);
        write(out, "\r\n--" + boundary + "\r\n");
        write(out, "Content-Disposition: form-data; name=\"padding\"\r\n\r\n");
        String tail = "\r\n--" + boundary + "--\r\n";
        int padding = target - out.size() - tail.length();
        assertTrue(padding > 0, "target body is smaller than the fixed multipart overhead");
        byte[] filler = new byte[padding];
        Arrays.fill(filler, (byte) 'P');
        out.writeBytes(filler);
        write(out, tail);
        assertEquals(target, out.size(), "mutation body must be exactly 12 MB + 1");
        return out.toByteArray();
    }

    private String fetchCsrf() throws Exception {
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(
                        URI.create(base() + "/api/auth/csrf"))
                .timeout(Duration.ofSeconds(20)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        JsonNode node = objectMapper.readTree(response.body());
        assertNotNull(node.get("token"));
        return node.get("token").asText();
    }

    private HttpResponse<String> postJson(String path, Map<String, String> body,
                                          String csrf) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(base() + path))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("X-CSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<byte[]> upload(byte[] content, String csrf) throws Exception {
        String boundary = "----sfs-c06-" + randomHex(8);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        write(body, "--" + boundary + "\r\n");
        write(body, "Content-Disposition: form-data; name=\"file\"; filename=\"c06.pdf\"\r\n");
        write(body, "Content-Type: application/pdf\r\n\r\n");
        body.writeBytes(content);
        write(body, "\r\n--" + boundary + "--\r\n");

        HttpRequest request = HttpRequest.newBuilder(URI.create(base() + "/api/files"))
                .timeout(Duration.ofMinutes(2))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Accept", "application/json")
                .header("X-CSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
    }

    private static void write(ByteArrayOutputStream out, String value) {
        out.writeBytes(value.getBytes(StandardCharsets.US_ASCII));
    }
}
