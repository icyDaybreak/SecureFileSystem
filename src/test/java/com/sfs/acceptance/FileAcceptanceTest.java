package com.sfs.acceptance;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P2 red skeleton for R-09, R-10, R-12, R-13, R-14 and R-15.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FileAcceptanceTest extends AcceptanceTestSupport {

    @Test
    void uploadThenDownloadRoundTripsBytes() throws Exception {
        String username = uniqueUsername("file");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        byte[] data = samplePdf(2048, "roundtrip");

        long fileId = upload(session, "roundtrip.pdf", "application/pdf", data);

        mockMvc.perform(get("/api/files/{id}/content", fileId).session(session))
                .andExpect(status().isOk())
                .andExpect(content().bytes(data));
    }

    @Test
    void uploadRejectsOversize() throws Exception {
        String username = uniqueUsername("size");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        Set<Path> before = objectFilesSnapshot();
        byte[] tooLarge = samplePdf(10 * 1024 * 1024 + 1, "oversize");

        mockMvc.perform(multipart("/api/files")
                        .file(new MockMultipartFile("file", "too-large.pdf", "application/pdf", tooLarge))
                        .session(session)
                        .with(csrf()))
                .andExpect(status().isPayloadTooLarge());

        assertEquals(before, objectFilesSnapshot(), "rejected upload must not leave an object");
    }

    @Test
    void uploadRejectsNonWhitelistedAndMismatchedTypes() throws Exception {
        String username = uniqueUsername("type");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        Set<Path> before = objectFilesSnapshot();

        assertUploadRejected(session, "evil.jsp", "text/plain", samplePdf(128, "jsp"));
        assertUploadRejected(session, "a.pdf.exe", "application/octet-stream", samplePdf(128, "double"));

        assertEquals(before, objectFilesSnapshot(), "rejected uploads must not leave objects");
    }

    @Test
    void listPaginatesTwentyPerPageAndHidesOtherUsersFiles() throws Exception {
        String alice = uniqueUsername("alice");
        String bob = uniqueUsername("bob");
        String password = generatedPassword();
        register(alice, password);
        register(bob, password);
        MockHttpSession aliceSession = login(alice, password);
        MockHttpSession bobSession = login(bob, password);

        for (int index = 0; index < 25; index++) {
            upload(aliceSession, String.format("alice-%02d.pdf", index), "application/pdf",
                    samplePdf(128, "alice-" + index));
        }
        for (int index = 0; index < 3; index++) {
            upload(bobSession, String.format("bob-%02d.pdf", index), "application/pdf",
                    samplePdf(128, "bob-" + index));
        }

        MvcResult firstPage = mockMvc.perform(get("/api/files")
                        .param("page", "0")
                        .session(aliceSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(20))
                .andReturn();
        JsonNode page0 = json(firstPage);
        assertEquals(20, page0.get("items").size());
        assertEquals(25, page0.get("total").asInt());
        assertFalse(names(page0.get("items")).stream().anyMatch(name -> name.startsWith("bob-")));

        MvcResult secondPage = mockMvc.perform(get("/api/files")
                        .param("page", "1")
                        .session(aliceSession))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode page1 = json(secondPage);
        assertEquals(5, page1.get("items").size());
        assertFalse(names(page1.get("items")).stream().anyMatch(name -> name.startsWith("bob-")));
    }

    @Test
    void deleteIsOwnerOnlyAndRemovesObject() throws Exception {
        String alice = uniqueUsername("owner");
        String bob = uniqueUsername("other");
        String password = generatedPassword();
        register(alice, password);
        register(bob, password);
        MockHttpSession aliceSession = login(alice, password);
        MockHttpSession bobSession = login(bob, password);
        byte[] data = samplePdf(512, "delete");
        long fileId = upload(aliceSession, "delete-me.pdf", "application/pdf", data);
        int before = objectFiles().size();

        mockMvc.perform(delete("/api/files/{id}", fileId).session(bobSession).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/files/{id}/content", fileId).session(aliceSession))
                .andExpect(status().isOk())
                .andExpect(content().bytes(data));

        mockMvc.perform(delete("/api/files/{id}", fileId).session(aliceSession).with(csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/files/{id}/content", fileId).session(aliceSession))
                .andExpect(status().isNotFound());
        assertEquals(before - 1, objectFiles().size(), "deleted file object must be removed");
    }

    @Test
    void detailExposesFiveMetadataItemsOnly() throws Exception {
        String username = uniqueUsername("meta");
        String password = generatedPassword();
        register(username, password);
        MockHttpSession session = login(username, password);
        byte[] data = samplePdf(1024, "metadata");
        long fileId = upload(session, "metadata.pdf", "application/pdf", data);

        mockMvc.perform(get("/api/files/{id}", fileId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(fileId))
                .andExpect(jsonPath("$.originalName").value("metadata.pdf"))
                .andExpect(jsonPath("$.size").value(data.length))
                .andExpect(jsonPath("$.mimeType").value("application/pdf"))
                .andExpect(jsonPath("$.uploadedAt").isString())
                .andExpect(jsonPath("$.owner").value(username))
                .andExpect(jsonPath("$.storageKey").doesNotExist())
                .andExpect(jsonPath("$.sha256").doesNotExist())
                .andExpect(jsonPath("$.nonce").doesNotExist())
                .andExpect(jsonPath("$.path").doesNotExist())
                .andExpect(jsonPath("$.absolutePath").doesNotExist());
    }

    private void assertUploadRejected(MockHttpSession session, String filename, String contentType,
                                      byte[] bytes) throws Exception {
        mockMvc.perform(multipart("/api/files")
                        .file(new MockMultipartFile("file", filename, contentType, bytes))
                        .session(session)
                        .with(csrf()))
                .andExpect(status().isBadRequest());
    }
}
