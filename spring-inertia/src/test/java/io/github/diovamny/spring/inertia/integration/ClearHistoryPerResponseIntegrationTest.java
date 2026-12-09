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
 * Per-response {@code clearHistory} with the global
 * {@code inertia.clear-history} flag disabled.
 */
@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false"
})
@AutoConfigureMockMvc
class ClearHistoryPerResponseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void defaultHistoryFlagsAreOmittedWhenFalse() throws Exception {
        mockMvc.perform(get("/history-default")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            // P1-3: flags are omitted when value effective false/absent.
            .andExpect(content().string(not(containsString("\"encryptHistory\""))))
            .andExpect(content().string(not(containsString("\"clearHistory\""))))
            .andExpect(content().string(not(containsString("\"preserveFragment\""))));
    }

    @Test
    void perRequestClearHistoryTrueOverridesDefault() throws Exception {
        mockMvc.perform(get("/history-clear-on")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("\"clearHistory\":true")));
    }

    @Test
    void perRequestEncryptHistoryTrueOverridesDefault() throws Exception {
        mockMvc.perform(get("/history-encrypt-on")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("\"encryptHistory\":true")));
    }
}
