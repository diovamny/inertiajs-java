package io.github.diovamny.spring.inertia.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** P1-6 Spring transport: `inertia.version-require-client-header=true`. */
@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.version-require-client-header=true",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false"
})
@AutoConfigureMockMvc
class VersionRequireClientHeaderSpringIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void absentHeaderIs409OnGetInertia() throws Exception {
        mockMvc.perform(get("/optional")
                .header("X-Inertia", "true"))
            .andExpect(status().isConflict());
    }

    @Test
    void blankHeaderIs409OnGetInertia() throws Exception {
        mockMvc.perform(get("/optional")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "   "))
            .andExpect(status().isConflict());
    }

    @Test
    void matchingHeaderIsOk() throws Exception {
        mockMvc.perform(get("/optional")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk());
    }

    @Test
    void differentNonBlankHeaderIs409() throws Exception {
        mockMvc.perform(get("/optional")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "other-version"))
            .andExpect(status().isConflict());
    }

    @Test
    void prefetchNever409() throws Exception {
        mockMvc.perform(get("/optional")
                .header("X-Inertia", "true")
                .header("Purpose", "prefetch"))
            .andExpect(status().isOk());
    }
}
