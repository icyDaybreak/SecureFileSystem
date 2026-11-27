package com.sfs.acceptance;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.sfs.audit.AuditActions;
import com.sfs.crypto.AesGcmObjectCipher;
import com.sfs.crypto.EncryptedObject;
import com.sfs.crypto.MasterKeyProvider;
import com.sfs.dto.ApiErrors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.spec.SecretKeySpec;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.HexFormat;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P4-cleanup-B, C-01..C-08 (C-06 lives in its own RANDOM_PORT class).
 * Test-only additions.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CleanupCCryptoAcceptanceTest extends CleanupBTestSupport {

    @Autowired
    private AesGcmObjectCipher cipher;

    @TempDir
    Path c05TempDir;

    // ------------------------------------------------------------------
    // C-01
    // ------------------------------------------------------------------

    @Test
    @DisplayName("C-01 密文/DB nonce 绑定：对象前 12B = files.nonce，长度 = 明文 + 28")
    void c01StoredNonceMatchesDatabase() throws Exception {
        String username = uniqueUsername("c01");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        String marker = "C01_PLAINTEXT_MARKER";
        byte[] plain = samplePdf(4096, marker);
        long id = upload(session, "c01.pdf", "application/pdf", plain);

        byte[] stored = Files.readAllBytes(objectPath(storageKey(id)));
        assertEquals(plain.length + 28, stored.length, "12B nonce + ciphertext + 16B tag");
        assertArrayEquals(nonceColumn(id), Arrays.copyOf(stored, 12),
                "the first 12 stored bytes must be the DB nonce");
        assertFalse(new String(firstBytes(stored, 16), StandardCharsets.ISO_8859_1)
                .startsWith("%PDF"), "stored bytes must not start with the plaintext header");
        assertFalse(new String(stored, StandardCharsets.ISO_8859_1).contains(marker),
                "plaintext marker must not appear in the object");
        assertEquals(plain.length, sizeColumn(id));
    }

    // ------------------------------------------------------------------
    // C-02
    // ------------------------------------------------------------------

    @Test
    @DisplayName("C-02 分位置篡改：nonce/中段/tag 各 1 字节均 409，审计 reason 精确")
    void c02TamperingAtThreePositions() throws Exception {
        String username = uniqueUsername("c02");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        String marker = "C02_PLAINTEXT_MARKER";

        int[] positions = {0, -2, -1}; // nonce, computed ciphertext middle, tag tail
        for (int position : positions) {
            long id = upload(session, "c02-" + Math.abs(position) + ".pdf",
                    "application/pdf", samplePdf(512, marker));
            Path object = objectPath(storageKey(id));
            byte[] stored = Files.readAllBytes(object);
            int index;
            if (position == 0) {
                index = 0;
            } else if (position == -1) {
                index = stored.length - 1;
            } else {
                index = 12 + (stored.length - 28) / 2;
                assertTrue(index > 12 && index < stored.length - 16,
                        "computed middle must sit inside the ciphertext body");
            }
            stored[index] ^= 0x01;
            Files.write(object, stored);

            MvcResult result = mockMvc.perform(get("/api/files/{id}/content", id)
                            .session(session).accept(MediaType.APPLICATION_JSON))
                    .andExpect(status().isConflict())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.code").value("INTEGRITY_FAILURE"))
                    .andExpect(jsonPath("$.message").value(ApiErrors.INTEGRITY_FAILURE.message()))
                    .andExpect(content().string(not(containsString(marker))))
                    .andReturn();
            assertTrue(result.getResponse().getContentLength() < 512,
                    "409 body must be only code/message");

            List<Map<String, Object>> rows = deniedDownloadRows(username);
            assertFalse(rows.isEmpty());
            String reason = String.valueOf(rows.get(rows.size() - 1).get("reason_code"));
            assertEquals(position == 0 ? AuditActions.NONCE_MISMATCH : AuditActions.TAMPERED,
                    reason, "position " + index + " must map to its own audit reason");
        }
    }

    // ------------------------------------------------------------------
    // C-03
    // ------------------------------------------------------------------

    @Test
    @DisplayName("C-03 摘要/长度分支：改 files.sha256 / size_bytes → 409，恢复后 200")
    void c03DigestAndLengthBranches() throws Exception {
        String username = uniqueUsername("c03");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        byte[] plain = samplePdf(1024, "C03_PLAINTEXT_MARKER");
        long id = upload(session, "c03-sha.pdf", "application/pdf", plain);
        String originalSha = sha256Column(id);

        jdbc.update("UPDATE files SET sha256=? WHERE id=?", "0".repeat(64), id);
        mockMvc.perform(get("/api/files/{id}/content", id)
                        .session(session).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INTEGRITY_FAILURE"));
        assertEquals(AuditActions.DIGEST_MISMATCH,
                deniedDownloadRows(username).get(0).get("reason_code"));

        jdbc.update("UPDATE files SET sha256=? WHERE id=?", originalSha, id);
        mockMvc.perform(get("/api/files/{id}/content", id).session(session))
                .andExpect(status().isOk())
                .andExpect(content().bytes(plain));

        long second = upload(session, "c03-size.pdf", "application/pdf", plain);
        jdbc.update("UPDATE files SET size_bytes=size_bytes+1 WHERE id=?", second);
        mockMvc.perform(get("/api/files/{id}/content", second)
                        .session(session).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INTEGRITY_FAILURE"));
        assertEquals(AuditActions.DIGEST_MISMATCH,
                deniedDownloadRows(username).get(1).get("reason_code"));
    }

    // ------------------------------------------------------------------
    // C-04
    // ------------------------------------------------------------------

    @Test
    @DisplayName("C-04 缺对象：删对象后 500 固定体，无路径/storageKey")
    void c04MissingObjectIsFixed500() throws Exception {
        String username = uniqueUsername("c04");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        long id = upload(session, "c04.pdf", "application/pdf", samplePdf(512, "c04"));
        String key = storageKey(id);
        Files.delete(objectPath(key));

        MvcResult result = mockMvc.perform(get("/api/files/{id}/content", id)
                        .session(session).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value(ApiErrors.INTERNAL_ERROR.message()))
                .andExpect(content().string(not(containsString(key))))
                .andExpect(content().string(not(containsString("Exception"))))
                .andExpect(content().string(not(containsString("objects/"))))
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertEquals(Set.of("code", "message"), fieldNames(body));
        assertEquals(AuditActions.OBJECT_MISSING,
                deniedDownloadRows(username).get(0).get("reason_code"));
    }

    private static Set<String> fieldNames(String json) throws Exception {
        Set<String> names = new HashSet<>();
        new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(json).fieldNames().forEachRemaining(names::add);
        return names;
    }

    // ------------------------------------------------------------------
    // C-05
    // ------------------------------------------------------------------

    @Test
    @DisplayName("C-05 密钥矩阵：缺失/空白/非法 Base64/31B/33B 固定消息，32B 合法")
    void c05MasterKeyMatrix() throws Exception {
        Method parse = MasterKeyProvider.class.getDeclaredMethod("parse", String.class);
        parse.setAccessible(true);

        String base64Of31 = Base64.getEncoder().encodeToString(new byte[31]);
        String base64Of33 = Base64.getEncoder().encodeToString(new byte[33]);
        List<String> invalid = new ArrayList<>();
        invalid.add(null);
        invalid.add("   ");
        invalid.add("@@@not-base64@@@");
        invalid.add(base64Of31);
        invalid.add(base64Of33);

        for (String value : invalid) {
            InvocationTargetException thrown = assertThrows(InvocationTargetException.class,
                    () -> parse.invoke(null, value));
            Throwable cause = thrown.getCause();
            assertInstanceOf(IllegalStateException.class, cause);
            assertEquals(MasterKeyProvider.ERROR_MESSAGE, cause.getMessage());
            assertEquals(null, cause.getCause(), "the message must be the only detail");
            if (value != null) {
                assertFalse(cause.getMessage().contains(value), "no key value in the message");
            }
        }

        String valid = Base64.getEncoder().encodeToString(new byte[32]);
        SecretKeySpec key = (SecretKeySpec) parse.invoke(null, valid);
        assertNotNull(key);
        assertEquals("AES", key.getAlgorithm());
        assertEquals(32, key.getEncoded().length);
    }

    @Test
    @DisplayName("C-05b 真实进程启动：5 类非法 key → exit 1 + 冻结消息恰好 1 次，mvn test 内自动跑")
    void c05ProcessStartupFailsWithSingleFrozenMessage() throws Exception {
        String javaExecutable = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java").toString();
        String classpath = System.getProperty("surefire.test.class.path",
                System.getProperty("java.class.path"));
        String base64Of31 = Base64.getEncoder().encodeToString(new byte[31]);
        String base64Of33 = Base64.getEncoder().encodeToString(new byte[33]);

        record KeyCase(String name, String value) {
        }
        List<KeyCase> cases = List.of(
                new KeyCase("missing", null),
                new KeyCase("blank", "   "),
                new KeyCase("malformed", "@@@not-base64@@@"),
                new KeyCase("31B", base64Of31),
                new KeyCase("33B", base64Of33));

        for (KeyCase keyCase : cases) {
            Path log = c05TempDir.resolve(keyCase.name() + ".log");
            ProcessBuilder processBuilder = new ProcessBuilder(
                    javaExecutable, "-cp", classpath, "com.sfs.SfsApplication");
            processBuilder.redirectErrorStream(true);
            processBuilder.redirectOutput(log.toFile());
            if (keyCase.value() == null) {
                processBuilder.environment().remove(MasterKeyProvider.ENV_VAR);
            } else {
                processBuilder.environment().put(MasterKeyProvider.ENV_VAR, keyCase.value());
            }

            Process process = processBuilder.start();
            boolean exited = process.waitFor(90, TimeUnit.SECONDS);
            if (!exited) {
                process.destroyForcibly();
            }
            assertTrue(exited, keyCase.name() + " must exit within 90s");
            String output = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
            assertEquals(1, process.exitValue(), keyCase.name() + " must exit 1; output=" + output);
            assertEquals(1, occurrences(output, MasterKeyProvider.ERROR_MESSAGE),
                    keyCase.name() + " must print the frozen message exactly once; output=" + output);
            if (keyCase.value() != null && !keyCase.value().isBlank()) {
                assertFalse(output.contains(keyCase.value()),
                        keyCase.name() + " must not echo the key; output=" + output);
            }
        }
    }

    private static int occurrences(String text, String needle) {
        int count = 0;
        for (int index = text.indexOf(needle); index >= 0; index = text.indexOf(needle, index + needle.length())) {
            count++;
        }
        return count;
    }

    // ------------------------------------------------------------------
    // C-07
    // ------------------------------------------------------------------

    @Test
    @DisplayName("C-07 脱敏回归：上传/下载/篡改/缺对象日志与错误响应 0 命中")
    void c07NoSensitiveMaterialInLogsOrErrorBodies() throws Exception {
        String masterKey = System.getenv("SFS_MASTER_KEY");
        String dbPassword = System.getenv("SPRING_DATASOURCE_PASSWORD");
        assertNotNull(masterKey, "test-env must provide SFS_MASTER_KEY");
        assertNotNull(dbPassword, "test-env must provide the DB password");
        String marker = "C07_PLAINTEXT_MARKER";

        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        Level previous = root.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        root.addAppender(appender);
        root.setLevel(Level.INFO);
        try {
            // Capture probe: proves the appender is live before the negative
            // scan. Success paths do not emit a log line, so without this a
            // zero-event run would make every absent-material assertion vacuous.
            root.info("C07_CANARY_CAPTURE_PROBE");
            String username = uniqueUsername("c07");
            String password = generatedPassword();
            register(username, password);
            MockHttpSession session = login(username, password);

            long ok = upload(session, "c07-ok.pdf", "application/pdf", samplePdf(1024, marker));
            String okKey = storageKey(ok);
            mockMvc.perform(get("/api/files/{id}/content", ok).session(session))
                    .andExpect(status().isOk())
                    .andExpect(content().bytes(samplePdf(1024, marker)));

            long tampered = upload(session, "c07-409.pdf", "application/pdf",
                    samplePdf(1024, marker + "-409"));
            String tamperedKey = storageKey(tampered);
            Path tamperedObject = objectPath(tamperedKey);
            byte[] stored = Files.readAllBytes(tamperedObject);
            stored[stored.length - 1] ^= 0x01;
            Files.write(tamperedObject, stored);
            MvcResult conflict = mockMvc.perform(get("/api/files/{id}/content", tampered)
                            .session(session).accept(MediaType.APPLICATION_JSON))
                    .andExpect(status().isConflict())
                    .andReturn();

            long missing = upload(session, "c07-500.pdf", "application/pdf",
                    samplePdf(1024, marker + "-500"));
            String missingKey = storageKey(missing);
            Files.delete(objectPath(missingKey));
            MvcResult serverError = mockMvc.perform(get("/api/files/{id}/content", missing)
                            .session(session).accept(MediaType.APPLICATION_JSON))
                    .andExpect(status().isInternalServerError())
                    .andReturn();

            // Prove the observed actions really happened: the success path
            // intentionally emits no log line, so the audit trail is the
            // positive event record behind the negative log scan.
            assertEquals(3, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM audit_logs WHERE actor_name=? AND action=? AND result=?",
                    Integer.class, username, AuditActions.FILE_UPLOAD, AuditActions.SUCCESS),
                    "three uploads must leave three FILE_UPLOAD/SUCCESS rows");
            assertEquals(1, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM audit_logs WHERE actor_name=? AND action=? AND result=?",
                    Integer.class, username, AuditActions.FILE_DOWNLOAD, AuditActions.SUCCESS),
                    "the successful download must leave one FILE_DOWNLOAD/SUCCESS row");

            String logs = appender.list.stream()
                    .map(event -> event.getFormattedMessage()
                            + (event.getThrowableProxy() == null ? ""
                            : " | " + event.getThrowableProxy().getClassName()
                            + ": " + event.getThrowableProxy().getMessage()))
                    .reduce("", (left, right) -> left + right + "\n");
            assertTrue(logs.contains("C07_CANARY_CAPTURE_PROBE"),
                    "the appender must capture at least one event; "
                            + "otherwise the negative scan is vacuous");
            for (String key : List.of(okKey, tamperedKey, missingKey)) {
                assertNoKeyMaterial(logs, key, marker, masterKey, dbPassword);
                assertNoKeyMaterial(conflict.getResponse().getContentAsString(StandardCharsets.UTF_8),
                        key, marker, masterKey, dbPassword);
                assertNoKeyMaterial(serverError.getResponse().getContentAsString(StandardCharsets.UTF_8),
                        key, marker, masterKey, dbPassword);
            }
            assertFalse(logs.contains("test-storage"), "storage root must not be logged");
            assertFalse(conflict.getResponse().getContentAsString(StandardCharsets.UTF_8)
                    .contains("test-storage"));

            assertEquals(Set.of("code", "message"), fieldNames(
                    conflict.getResponse().getContentAsString(StandardCharsets.UTF_8)));
            assertEquals(Set.of("code", "message"), fieldNames(
                    serverError.getResponse().getContentAsString(StandardCharsets.UTF_8)));
        } finally {
            root.detachAppender(appender);
            root.setLevel(previous);
        }
    }

    // ------------------------------------------------------------------
    // C-08
    // ------------------------------------------------------------------

    @Test
    @DisplayName("C-08 nonce 唯一性：连续 1000 次加密，nonce 去重后仍 1000")
    void c08NonceUniqueness1000() {
        Set<String> nonces = new HashSet<>();
        byte[] plain = new byte[64];
        Arrays.fill(plain, (byte) 0x42);
        for (int i = 0; i < 1000; i++) {
            EncryptedObject encrypted = cipher.encrypt(plain);
            assertEquals(12, encrypted.nonce().length);
            assertEquals(plain.length + 28, encrypted.bytes().length);
            assertTrue(nonces.add(HexFormat.of().formatHex(encrypted.nonce())),
                    "nonce collision at iteration " + i);
        }
        assertEquals(1000, nonces.size());
    }
}
