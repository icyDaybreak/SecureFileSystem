package com.sfs.acceptance;

import org.junit.jupiter.api.Test;import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P2 red skeleton for R-18, R-19, R-20, R-21 and R-22.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AclAcceptanceTest extends AcceptanceTestSupport {

    @Test
    void nonOwnerGetsSame403AsMissingFile() throws Exception {
        String alice = uniqueUsername("alice");
        String bob = uniqueUsername("bob");
        String password = generatedPassword();
        register(alice, password);
        register(bob, password);
        MockHttpSession aliceSession = login(alice, password);
        MockHttpSession bobSession = login(bob, password);
        byte[] data = samplePdf(512, "acl-secret-canary");
        long fileId = upload(aliceSession, "private.pdf", "application/pdf", data);

        MvcResult existingDetail = mockMvc.perform(get("/api/files/{id}", fileId).session(bobSession))
                .andExpect(status().isForbidden())
                .andReturn();
        MvcResult missingDetail = mockMvc.perform(get("/api/files/{id}", 999_999_999L).session(bobSession))
                .andExpect(status().isForbidden())
                .andReturn();
        assertArrayEquals(existingDetail.getResponse().getContentAsByteArray(),
                missingDetail.getResponse().getContentAsByteArray(),
                "existing-but-forbidden and missing-file bodies must be byte-identical");

        MvcResult existingContent = mockMvc.perform(get("/api/files/{id}/content", fileId).session(bobSession))
                .andExpect(status().isForbidden())
                .andReturn();
        MvcResult missingContent = mockMvc.perform(get("/api/files/{id}/content", 999_999_999L).session(bobSession))
                .andExpect(status().isForbidden())
                .andReturn();
        assertArrayEquals(existingContent.getResponse().getContentAsByteArray(),
                missingContent.getResponse().getContentAsByteArray());
        assertFalse(text(existingContent.getResponse().getContentAsByteArray())
                .contains("acl-secret-canary"), "403 response must not leak file bytes");
    }

    @Test
    void grantDownloadAllowsGranteeToDownload() throws Exception {
        String alice = uniqueUsername("grantor");
        String bob = uniqueUsername("grantee");
        String password = generatedPassword();
        register(alice, password);
        register(bob, password);
        MockHttpSession aliceSession = login(alice, password);
        MockHttpSession bobSession = login(bob, password);
        byte[] data = samplePdf(1024, "shared");
        long fileId = upload(aliceSession, "shared.pdf", "application/pdf", data);

        grant(aliceSession, fileId, bob, "DOWNLOAD", null);

        mockMvc.perform(get("/api/files/{id}/content", fileId).session(bobSession))
                .andExpect(status().isOk())
                .andExpect(content().bytes(data));
    }

    @Test
    void revokeBlocksNextAccessImmediately() throws Exception {
        String alice = uniqueUsername("revoker");
        String bob = uniqueUsername("revokee");
        String password = generatedPassword();
        register(alice, password);
        long bobId = register(bob, password);
        MockHttpSession aliceSession = login(alice, password);
        MockHttpSession bobSession = login(bob, password);
        long fileId = upload(aliceSession, "revoked.pdf", "application/pdf", samplePdf(512, "revoked"));

        grant(aliceSession, fileId, bob, "DOWNLOAD", null);
        mockMvc.perform(get("/api/files/{id}/content", fileId).session(bobSession))
                .andExpect(status().isOk());

        revoke(aliceSession, fileId, bobId);

        mockMvc.perform(get("/api/files/{id}/content", fileId).session(bobSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void expiredGrantIsDenied() throws Exception {
        String alice = uniqueUsername("expiry");
        String bob = uniqueUsername("expired");
        String password = generatedPassword();
        register(alice, password);
        register(bob, password);
        MockHttpSession aliceSession = login(alice, password);
        MockHttpSession bobSession = login(bob, password);
        long fileId = upload(aliceSession, "expiring.pdf", "application/pdf", samplePdf(512, "expiring"));
        String expiresAt = OffsetDateTime.now().plusSeconds(3)
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);

        grant(aliceSession, fileId, bob, "VIEW", expiresAt);
        Thread.sleep(4_000);

        mockMvc.perform(get("/api/files/{id}", fileId).session(bobSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void granteeCannotRegrantAndNonOwnerCannotGrant() throws Exception {
        String alice = uniqueUsername("acl-alice");
        String bob = uniqueUsername("acl-bob");
        String carol = uniqueUsername("acl-carol");
        String password = generatedPassword();
        register(alice, password);
        register(bob, password);
        register(carol, password);
        MockHttpSession aliceSession = login(alice, password);
        MockHttpSession bobSession = login(bob, password);
        MockHttpSession carolSession = login(carol, password);
        long fileId = upload(aliceSession, "policy.pdf", "application/pdf", samplePdf(512, "policy"));
        grant(aliceSession, fileId, bob, "DOWNLOAD", null);

        for (int attempt = 0; attempt < 5; attempt++) {
            assertGrantRejected(bobSession, fileId, carol);
        }
        for (int attempt = 0; attempt < 5; attempt++) {
            assertGrantRejected(carolSession, fileId, bob);
        }
    }

    @Test
    void adminCannotDownloadFileContent() throws Exception {
        String alice = uniqueUsername("admin-target");
        String password = generatedPassword();
        register(alice, password);
        MockHttpSession aliceSession = login(alice, password);
        long fileId = upload(aliceSession, "private.pdf", "application/pdf", samplePdf(512, "admin-cannot-read"));
        MockHttpSession adminSession = adminSession();

        mockMvc.perform(get("/api/files/{id}/content", fileId).session(adminSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/files/{id}", fileId).session(adminSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCannotGrantToFileOwner() throws Exception {
        String owner = uniqueUsername("owner");
        String password = generatedPassword();
        register(owner, password);
        MockHttpSession ownerSession = login(owner, password);
        long fileId = upload(ownerSession, "owner-receiver.pdf", "application/pdf",
                samplePdf(256, "owner-receiver"));
        MockHttpSession adminSession = adminSession();

        MvcResult result = mockMvc.perform(post("/api/files/{id}/permissions", fileId)
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "granteeUsername", owner,
                                "permission", "VIEW"))))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertEquals("{\"code\":\"VALIDATION_ERROR\",\"message\":\"不能授权给文件所有者\"}",
                text(result.getResponse().getContentAsByteArray()));
    }

    private void assertGrantRejected(MockHttpSession session, long fileId, String grantee) throws Exception {
        mockMvc.perform(post("/api/files/{id}/permissions", fileId)
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of(
                                "granteeUsername", grantee,
                                "permission", "DOWNLOAD"))))
                .andExpect(status().isForbidden());
    }
}
