package io.github.diovamny.spring.inertia.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Global {@code inertia.clear-history=true}: pages opt out per response via
 * {@code inertia.setClearHistory(false)}.
 */
@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false",
    "inertia.clear-history=true"
})
@AutoConfigureMockMvc
class ClearHistoryGlobalIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void globalClearHistoryTrueApplies() throws Exception {
        mockMvc.perform(get("/history-default")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("\"clearHistory\":true")));
    }

    @Test
    void perRequestFalseOverridesGlobalTrue() throws Exception {
        mockMvc.perform(get("/history-clear-off")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            // P1-3: per-request `false` overrides global `true`; flag omitted when false.
            .andExpect(content().string(not(containsString("\"clearHistory\""))));
    }
}
