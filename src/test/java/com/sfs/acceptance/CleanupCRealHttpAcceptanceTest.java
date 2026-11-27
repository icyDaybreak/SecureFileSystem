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
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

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

    private String base() {
        return "http://127.0.0.1:" + port;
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
