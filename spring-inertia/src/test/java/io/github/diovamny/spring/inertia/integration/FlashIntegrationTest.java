package io.github.diovamny.spring.inertia.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import static org.hamcrest.Matchers.equalTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static io.github.diovamny.spring.inertia.testing.InertiaResultMatchers.inertia;

@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false"
})
@AutoConfigureMockMvc
class FlashIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void flashSurvivesRedirectIntoNextPage() throws Exception {
        var session = new MockHttpSession();
        mockMvc.perform(post("/submit")
                .session(session)
                .header("X-Inertia", "true"))
            .andExpect(status().isSeeOther())
            .andExpect(header().string("Location", "/flash"));

        mockMvc.perform(get("/flash")
                .session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            // H03: messages live only in page.flash; the legacy flat prop
            // mirror is disabled by default.
            .andExpect(inertia().prop("message", org.hamcrest.Matchers.nullValue()))
            .andExpect(inertia().flash("message", equalTo("Saved")));
    }

    @Test
    void renderFlashSurvivesIntoNextPage() throws Exception {
        var session = new MockHttpSession();
        mockMvc.perform(get("/render-flash")
                .session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk());

        mockMvc.perform(get("/flash")
                .session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(inertia().prop("message", org.hamcrest.Matchers.nullValue()))
            .andExpect(inertia().flash("message", equalTo("Chained")));
    }

    @Test
    void flashSurvivesVersionMismatchThenDocumentLoad() throws Exception {
        var session = new MockHttpSession();
        mockMvc.perform(post("/submit").session(session).header("X-Inertia", "true"))
            .andExpect(status().isSeeOther());

        // Stale client version: the Inertia GET is answered with 409 and the
        // flash must not be consumed.
        mockMvc.perform(get("/flash").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "stale"))
            .andExpect(status().isConflict())
            // H06: the conflict is a navigation directive, so X-Inertia-Location
            // is absolute (public origin + path).
            .andExpect(header().string("X-Inertia-Location", "http://localhost:80/flash"));

        // The browser retries with a document load (correct version).
        mockMvc.perform(get("/flash").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(inertia().flash("message", equalTo("Saved")));

        // Exactly one consumption.
        mockMvc.perform(get("/flash").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(inertia().flash("message", org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void flashIsOneTime() throws Exception {
        var session = new MockHttpSession();
        mockMvc.perform(post("/submit").session(session).header("X-Inertia", "true"))
            .andExpect(status().isSeeOther());
        mockMvc.perform(get("/flash").session(session)
                .header("X-Inertia", "true").header("X-Inertia-Version", "test-version"))
            .andExpect(inertia().prop("message", org.hamcrest.Matchers.nullValue()))
            .andExpect(inertia().flash("message", equalTo("Saved")));
        mockMvc.perform(get("/flash").session(session)
                .header("X-Inertia", "true").header("X-Inertia-Version", "test-version"))
            .andExpect(inertia().prop("message", org.hamcrest.Matchers.nullValue()))
            .andExpect(inertia().flash("message", org.hamcrest.Matchers.nullValue()));
    }
}
