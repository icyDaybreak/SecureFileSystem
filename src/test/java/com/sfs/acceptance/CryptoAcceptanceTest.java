package com.sfs.acceptance;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P2 red skeleton for R-23, R-24 and R-26.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CryptoAcceptanceTest extends AcceptanceTestSupport {

    @Test
    void storedObjectHasNoPlaintextHeaderOrMarker() throws Exception {
        String username = uniqueUsername("crypto");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        String marker = "SFS-PLAINTEXT-CANARY-" + randomHex(4);
        byte[] plaintext = samplePdf(4096, marker);
        Set<Path> before = objectFilesSnapshot();

        upload(session, "encrypted.pdf", "application/pdf", plaintext);
        Path object = newObjectAfter(before);
        byte[] stored = read(object);

        assertEquals(plaintext.length + 12 + 16, stored.length,
                "stored format must be nonce(12) || ciphertext(N) || tag(16)");
        assertFalse(text(stored).contains(marker), "ciphertext must not contain the plaintext marker");
        assertFalse(Arrays.equals(firstBytes(plaintext, 16), firstBytes(stored, 16)),
                "ciphertext header must differ from the plaintext header");
    }

    @Test
    void tamperedCiphertextFailsDownload() throws Exception {
        String username = uniqueUsername("tamper");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        String marker = "TAMPER-PLAINTEXT-CANARY";
        byte[] plaintext = samplePdf(2048, marker);
        Set<Path> before = objectFilesSnapshot();
        long fileId = upload(session, "tamper.pdf", "application/pdf", plaintext);
        Path object = newObjectAfter(before);

        byte[] stored = read(object);
        stored[stored.length - 1] ^= 0x01;
        Files.write(object, stored);

        MvcResult result = mockMvc.perform(get("/api/files/{id}/content", fileId).session(session))
                .andExpect(status().isConflict())
                .andReturn();
        assertFalse(text(result.getResponse().getContentAsByteArray()).contains(marker),
                "a failed integrity check must not return plaintext");
    }

    @Test
    void downloadMatchesUploadedSha256() throws Exception {
        String username = uniqueUsername("digest");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        byte[] plaintext = samplePdf(8192, "digest-canary");
        long fileId = upload(session, "digest.pdf", "application/pdf", plaintext);

        MvcResult result = mockMvc.perform(get("/api/files/{id}/content", fileId).session(session))
                .andExpect(status().isOk())
                .andExpect(content().bytes(plaintext))
                .andReturn();

        assertEquals(sha256Hex(plaintext),
                sha256Hex(result.getResponse().getContentAsByteArray()),
                "downloaded bytes must keep the uploaded SHA-256");
    }

    @Test
    void nonceIsUniqueAcrossEncryptions() throws Exception {
        String username = uniqueUsername("nonce");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        byte[] plaintext = samplePdf(1024, "nonce-canary");
        Set<String> nonces = new HashSet<>();

        for (int index = 0; index < 5; index++) {
            Set<Path> before = objectFilesSnapshot();
            upload(session, "nonce-" + index + ".pdf", "application/pdf", plaintext);
            Path object = newObjectAfter(before);
            nonces.add(HexFormat.of().formatHex(firstBytes(read(object), 12)));
        }

        assertEquals(5, nonces.size(), "every encryption must use a fresh 96-bit nonce");
    }
}
