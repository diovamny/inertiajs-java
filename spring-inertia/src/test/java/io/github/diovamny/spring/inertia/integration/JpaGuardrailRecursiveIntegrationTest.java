package io.github.diovamny.spring.inertia.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import io.github.diovamny.spring.inertia.protocol.InertiaJpaSerializationException;

/** Recursive mode reaches nested maps that shallow mode intentionally skips. */
@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false",
    "inertia.guardrails.jpa.mode=error",
    "inertia.guardrails.jpa.depth=recursive"
})
@AutoConfigureMockMvc
@Import(JpaGuardrailTestConfig.class)
class JpaGuardrailRecursiveIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void detectsEntityInsideNestedMap() throws Exception {
        var result = mockMvc.perform(get("/jpa-guardrail-nested")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isInternalServerError())
            .andReturn();

        assertThat(result.getResolvedException())
            .isInstanceOf(InertiaJpaSerializationException.class)
            .hasMessageContaining("user.profile");
    }
}
