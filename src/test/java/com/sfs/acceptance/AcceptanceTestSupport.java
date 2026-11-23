package com.sfs.acceptance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Shared HTTP/disk helpers for the P2 acceptance skeleton.
 *
 * <p>Only HTTP behaviour and on-disk object behaviour are asserted. No internal
 * class, method or field name is referenced by the tests.</p>
 */
abstract class AcceptanceTestSupport {

    private static final SecureRandom RANDOM = new SecureRandom();

    protected static final Path STORAGE_ROOT = Path.of("target", "test-storage");
    protected static final String ADMIN_USERNAME = "adm_" + randomHex(12);
    protected static final String ADMIN_PASSWORD = generatedPassword();

    static {
        // Test-runtime values only; never committed and never real credentials.
        System.setProperty("sfs.storage.root", STORAGE_ROOT.toAbsolutePath().toString());
        System.setProperty("sfs.bootstrap-admin.username", ADMIN_USERNAME);
        System.setProperty("sfs.bootstrap-admin.password", ADMIN_PASSWORD);
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @BeforeEach
    void resetStorage() throws IOException {
        if (Files.exists(STORAGE_ROOT)) {
            try (Stream<Path> paths = Files.walk(STORAGE_ROOT)) {
                paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
            }
        }
        Files.createDirectories(STORAGE_ROOT);
    }

    protected static String randomHex(int bytes) {
        return HexFormat.of().formatHex(randomBytes(bytes));
    }

    protected static String generatedPassword() {
        return "Aa1" + Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(12));
    }

    private static byte[] randomBytes(int length) {
        byte[] value = new byte[length];
        RANDOM.nextBytes(value);
        return value;
    }

    protected static String uniqueUsername(String prefix) {
        return prefix + "_" + randomHex(6);
    }

    protected long register(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isCreated())
                .andReturn();
        return json(result).get("id").asLong();
    }

    protected MockHttpSession login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session, "login must create a server-side session");
        return session;
    }

    protected MockHttpSession adminSession() throws Exception {
        return login(ADMIN_USERNAME, ADMIN_PASSWORD);
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    protected long upload(MockHttpSession session, String filename, String contentType, byte[] bytes)
            throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/files")
                        .file(new MockMultipartFile("file", filename, contentType, bytes))
                        .session(session)
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();
        return json(result).get("id").asLong();
    }

    protected void grant(MockHttpSession owner, long fileId, String grantee, String permission,
                         String expiresAt) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("granteeUsername", grantee);
        body.put("permission", permission);
        if (expiresAt != null) {
            body.put("expiresAt", expiresAt);
        }
        mockMvc.perform(post("/api/files/{id}/permissions", fileId)
                        .session(owner)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(body)))
                .andExpect(status().isCreated());
    }

    protected void revoke(MockHttpSession owner, long fileId, long granteeId) throws Exception {
        mockMvc.perform(delete("/api/files/{id}/permissions/{granteeId}", fileId, granteeId)
                        .session(owner)
                        .with(csrf()))
                .andExpect(status().isNoContent());
    }

    protected Set<Path> objectFilesSnapshot() throws IOException {
        return new HashSet<>(objectFiles());
    }

    protected List<Path> objectFiles() throws IOException {
        Path objects = STORAGE_ROOT.resolve("objects");
        if (!Files.isDirectory(objects)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.walk(objects)) {
            return paths.filter(Files::isRegularFile).toList();
        }
    }

    protected Path newObjectAfter(Set<Path> before) throws IOException {
        List<Path> added = objectFiles().stream().filter(path -> !before.contains(path)).toList();
        assertEquals(1, added.size(), "expected exactly one new encrypted object on disk");
        return added.get(0);
    }

    protected static byte[] samplePdf(int size, String marker) {
        byte[] header = ("%PDF-1.7\n% " + marker + "\n").getBytes(StandardCharsets.UTF_8);
        byte[] data = new byte[Math.max(size, header.length)];
        System.arraycopy(header, 0, data, 0, header.length);
        return data;
    }

    protected static byte[] firstBytes(byte[] data, int count) {
        return java.util.Arrays.copyOf(data, Math.min(count, data.length));
    }

    protected static String sha256Hex(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    protected static byte[] read(Path path) throws IOException {
        return Files.readAllBytes(path);
    }

    protected static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    protected static List<String> names(JsonNode items) {
        List<String> names = new ArrayList<>();
        items.forEach(item -> names.add(item.get("originalName").asText()));
        return names;
    }
}
