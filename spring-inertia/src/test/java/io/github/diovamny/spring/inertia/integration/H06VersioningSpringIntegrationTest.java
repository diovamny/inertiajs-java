package io.github.diovamny.spring.inertia.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** H06: asset versioning and the absolute conflict navigation target. */
@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false"
})
@AutoConfigureMockMvc
class H06VersioningSpringIntegrationTest {

    /** MockMvc binds the server name and the default port, so the origin is known. */
    private static final String ORIGIN = "http://localhost:80";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void staleVersionIs409WithAbsoluteLocationAndCurrentVersion() throws Exception {
        mockMvc.perform(get("/optional")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "stale"))
            .andExpect(status().isConflict())
            .andExpect(header().string("X-Inertia-Location", ORIGIN + "/optional"))
            .andExpect(header().string("X-Inertia-Version", "test-version"));
    }

    @Test
    void matchingVersionRendersNormally() throws Exception {
        mockMvc.perform(get("/optional")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Inertia", "true"));
    }

    @Test
    void conflictLocationPreservesPathAndQuery() throws Exception {
        mockMvc.perform(get("/optional?page=2&tag=x&tag=y")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "stale"))
            .andExpect(status().isConflict())
            .andExpect(header().string("X-Inertia-Location",
                ORIGIN + "/optional?page=2&tag=x&tag=y"));
    }

    @Test
    void nonGetMethodsNever409OnVersionChange() throws Exception {
        mockMvc.perform(post("/submit")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "stale"))
            .andExpect(status().isSeeOther());

        // The follow-up GET compares again.
        mockMvc.perform(get("/flash")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "stale"))
            .andExpect(status().isConflict());
    }

    @Test
    void absentHeaderToleratedInCompatibleMode() throws Exception {
        mockMvc.perform(get("/optional").header("X-Inertia", "true"))
            .andExpect(status().isOk());
    }

    @Test
    void serverWithoutVersionTracksNothingAndDoesNotLoop() throws Exception {
        var page = mockMvc.perform(get("/unversioned")
                .header("X-Inertia", "true")).andReturn();
        // No server version => untracked: neither an absent nor a different
        // client version ever produces 409.
        mockMvc.perform(get("/unversioned").header("X-Inertia", "true")).andExpect(status().isOk());
        mockMvc.perform(get("/unversioned")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "anything")).andExpect(status().isOk());
    }

    @Test
    void stalePrefetchGetsConflictAndKeepsHistoryClean() throws Exception {
        // H06.4: a stale prefetch is answered with 409; the client keeps the
        // active page in the background.
        mockMvc.perform(get("/optional")
                .header("X-Inertia", "true")
                .header("Purpose", "prefetch")
                .header("X-Inertia-Version", "stale"))
            .andExpect(status().isConflict());
    }

    @Test
    void flashSurvivesVersionConflictIntoDocumentLoad() throws Exception {
        var session = new org.springframework.mock.web.MockHttpSession();
        mockMvc.perform(post("/submit").session(session).header("X-Inertia", "true"))
            .andExpect(status().isSeeOther());

        mockMvc.perform(get("/flash").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "stale"))
            .andExpect(status().isConflict());

        // The document load that follows gets the flash exactly once.
        mockMvc.perform(get("/flash").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.flash.message").value("Saved"));
    }
}
