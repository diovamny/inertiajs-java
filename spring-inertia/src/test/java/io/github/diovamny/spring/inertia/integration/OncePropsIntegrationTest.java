package io.github.diovamny.spring.inertia.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static io.github.diovamny.spring.inertia.testing.InertiaResultMatchers.inertia;

@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false"
})
@AutoConfigureMockMvc
class OncePropsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void oncePropIsDeliveredThenOmitted() throws Exception {
        // First request: once prop is delivered
        mockMvc.perform(get("/once")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(inertia().prop("notice", equalTo("Hello")));

        // Second request: client sends X-Inertia-Except-Once-Props with the tracking key
        mockMvc.perform(get("/once")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version")
                .header("X-Inertia-Except-Once-Props", "notice"))
            .andExpect(status().isOk())
            .andExpect(inertia().prop("notice", nullValue()));
    }

    @Test
    void explicitPartialDataOverridesExceptOnce() throws Exception {
        mockMvc.perform(get("/once")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version")
                .header("X-Inertia-Partial-Component", "OncePage")
                .header("X-Inertia-Partial-Data", "notice")
                .header("X-Inertia-Except-Once-Props", "notice"))
            .andExpect(status().isOk())
            .andExpect(inertia().prop("notice", equalTo("Hello")));
    }

    @Test
    void oncePropIsDeliveredInDifferentSessions() throws Exception {
        // Without X-Inertia-Except-Once-Props, once prop is delivered every time
        mockMvc.perform(get("/once")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(inertia().prop("notice", equalTo("Hello")));

        mockMvc.perform(get("/once")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(inertia().prop("notice", equalTo("Hello")));
    }

    /** H10.2: a remembered once prop must cost ZERO provider invocations. */
    @Test
    void exceptOnceOnFullVisitNeverInvokesTheSupplier() throws Exception {
        int before = io.github.diovamny.spring.inertia.integration.TestController.onceLazyResolved;

        mockMvc.perform(get("/once-lazy")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version")
                .header("X-Inertia-Except-Once-Props", "counter"))
            .andExpect(status().isOk())
            .andExpect(inertia().prop("counter", nullValue()))
            .andExpect(inertia().hasOnceProps("counter"));   // tracking metadata kept

        assertThat(io.github.diovamny.spring.inertia.integration.TestController.onceLazyResolved)
            .as("except-once must suppress the provider before resolving it")
            .isEqualTo(before);
    }

    /** H10.1 + H10.3: first delivery, then exactly one invocation per partial. */
    @Test
    void exceptOnceSupplierRunsOnceOnFirstVisitAndOncePerExplicitPartial() throws Exception {
        int before = io.github.diovamny.spring.inertia.integration.TestController.onceLazyResolved;

        // H10.1: first visit delivers the value and runs the supplier once.
        mockMvc.perform(get("/once-lazy")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(inertia().prop("counter", equalTo("once-value")));

        assertThat(io.github.diovamny.spring.inertia.integration.TestController.onceLazyResolved)
            .isEqualTo(before + 1);

        // H10.3: a matching partial reload for the key overrides the suppression.
        int afterFirst = io.github.diovamny.spring.inertia.integration.TestController.onceLazyResolved;
        mockMvc.perform(get("/once-lazy")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version")
                .header("X-Inertia-Partial-Component", "OncePage")
                .header("X-Inertia-Partial-Data", "counter")
                .header("X-Inertia-Except-Once-Props", "counter"))
            .andExpect(status().isOk())
            .andExpect(inertia().prop("counter", equalTo("once-value")));

        assertThat(io.github.diovamny.spring.inertia.integration.TestController.onceLazyResolved)
            .as("an explicitly selected once prop resolves exactly once per request")
            .isEqualTo(afterFirst + 1);
    }
}
