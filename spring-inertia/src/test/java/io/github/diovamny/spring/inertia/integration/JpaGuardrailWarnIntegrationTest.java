package io.github.diovamny.spring.inertia.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** Default JPA guardrail mode: warn and keep rendering the page. */
@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false",
    "inertia.guardrails.jpa.mode=warn"
})
@AutoConfigureMockMvc
@Import(JpaGuardrailTestConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class JpaGuardrailWarnIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void warnsAndStillRendersTheEntity(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/jpa-guardrail")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("passwordHash")));

        assertThat(output.toString()).contains("[INERTIA-JPA-001]");
    }
}
