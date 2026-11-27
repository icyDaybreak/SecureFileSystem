package com.sfs.acceptance;

import com.sfs.audit.AuditActions;
import com.sfs.dto.ApiErrors;
import com.sfs.security.AuthenticatedUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Shared helpers for the P4-cleanup-B test points. Purely test-side; the
 * production code is untouched.
 */
abstract class CleanupBTestSupport extends AcceptanceTestSupport {

    static final int TEN_MB = 10 * 1024 * 1024;
    static final int TWELVE_MB = 12 * 1024 * 1024;
    static final String OVERSIZE = ApiErrors.PAYLOAD_TOO_LARGE.message();
    static final String FORBIDDEN_FILE = ApiErrors.FILE_FORBIDDEN.message();
    static final String INTEGRITY = ApiErrors.INTEGRITY_FAILURE.message();
    static final String NOT_FOUND = ApiErrors.NOT_FOUND.message();
    static final String INTERNAL = ApiErrors.INTERNAL_ERROR.message();

    @Autowired
    protected JdbcTemplate jdbc;

    /**
     * Reads the real hidden {@code _csrf} field that Thymeleaf/Spring injects
     * into the upload form. The production template never writes the token by
     * hand, so this also guards that wiring.
     */
    protected String csrfFromPage(MockHttpSession session) throws Exception {
        MvcResult result = mockMvc.perform(get("/files").session(session))
                .andExpect(status().isOk())
                .andReturn();
        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile(
                "<input[^>]*name=\"_csrf\"[^>]*value=\"([^\"]+)\"").matcher(html);
        if (!matcher.find()) {
            matcher = Pattern.compile(
                    "<input[^>]*value=\"([^\"]+)\"[^>]*name=\"_csrf\"").matcher(html);
        }
        assertNotNull(matcher.find() ? matcher.group(1) : null,
                "upload form must contain the auto-injected _csrf hidden field");
        return matcher.group(1);
    }

    protected int oversizeCount(String actor) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE actor_name=? AND action=? "
                        + "AND result=? AND reason_code=?",
                Integer.class, actor, AuditActions.FILE_UPLOAD,
                AuditActions.DENIED, AuditActions.OVERSIZE);
        return count == null ? 0 : count;
    }

    protected List<Map<String, Object>> deniedDownloadRows(String actor) {
        return jdbc.queryForList(
                "SELECT actor_name, action, resource_type, result, reason_code "
                        + "FROM audit_logs WHERE actor_name=? AND action=? AND result=? "
                        + "ORDER BY id",
                actor, AuditActions.INTEGRITY_FAILURE, AuditActions.FAILURE);
    }

    protected String storageKey(long fileId) {
        return jdbc.queryForObject(
                "SELECT storage_key FROM files WHERE id=?", String.class, fileId);
    }

    protected String sha256Column(long fileId) {
        return jdbc.queryForObject(
                "SELECT sha256 FROM files WHERE id=?", String.class, fileId);
    }

    protected long sizeColumn(long fileId) {
        Long value = jdbc.queryForObject(
                "SELECT size_bytes FROM files WHERE id=?", Long.class, fileId);
        return value == null ? -1 : value;
    }

    protected byte[] nonceColumn(long fileId) {
        return jdbc.queryForObject(
                "SELECT nonce FROM files WHERE id=?", byte[].class, fileId);
    }

    protected Path objectPath(String storageKey) {
        return STORAGE_ROOT.resolve("objects")
                .resolve(storageKey.substring(0, 2))
                .resolve(storageKey.substring(2, 4))
                .resolve(storageKey);
    }

    /** Clears every row this actor produced, so a test can count exact events. */
    protected void clearAuditFor(String actor) {
        jdbc.update("DELETE FROM audit_logs WHERE actor_name=?", actor);
    }

    protected void authenticateInThisThread(AuthenticatedUser user) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                user, null, user.authorities()));
        SecurityContextHolder.setContext(context);
    }

    protected static byte[] sampleDocx() throws IOException {
        return zipOf(Map.of(
                "[Content_Types].xml",
                "<?xml version=\"1.0\"?><Types><Override PartName=\"/word/document.xml\"/></Types>",
                "word/document.xml",
                "<?xml version=\"1.0\"?><w:document/>"));
    }

    protected static byte[] sampleZip() throws IOException {
        return zipOf(Map.of("hello.txt", "hello"));
    }

    private static byte[] zipOf(Map<String, String> entries) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    /** Exact multipart body shape a real browser sends (raw, not MockMvc). */
    protected static byte[] rawMultipart(String boundary, byte[] file, String csrfToken) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeAscii(out, "--" + boundary + "\r\n");
        if (csrfToken != null) {
            writeAscii(out, "Content-Disposition: form-data; name=\"_csrf\"\r\n\r\n");
            writeAscii(out, csrfToken);
            writeAscii(out, "\r\n--" + boundary + "\r\n");
        }
        writeAscii(out, "Content-Disposition: form-data; name=\"file\"; filename=\"boundary.pdf\"\r\n");
        writeAscii(out, "Content-Type: application/pdf\r\n\r\n");
        out.writeBytes(file);
        writeAscii(out, "\r\n--" + boundary + "--\r\n");
        return out.toByteArray();
    }

    private static void writeAscii(ByteArrayOutputStream out, String value) {
        out.writeBytes(value.getBytes(StandardCharsets.US_ASCII));
    }

    protected static byte[] readIfExists(Path path) {
        try {
            return Files.exists(path) ? Files.readAllBytes(path) : new byte[0];
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }

    protected static void assertNoKeyMaterial(String text, String storageKey,
                                              String marker, String masterKey,
                                              String dbPassword) {
        assertEquals(-1, text.indexOf(storageKey), "storage key must never leak");
        assertEquals(-1, text.indexOf(marker), "plaintext marker must never leak");
        assertEquals(-1, text.indexOf(masterKey), "master key must never leak");
        assertEquals(-1, text.indexOf(dbPassword), "DB password must never leak");
    }
}
