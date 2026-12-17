package io.github.diovamny.spring.inertia.integration;

import static org.hamcrest.Matchers.equalTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** H02/H03/H08: precedence, flash placement and permanent empty errors. */
@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false"
})
@AutoConfigureMockMvc
class H02H03H08RegressionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void pageDeclarationWinsOverSharedValue() throws Exception {
        mockMvc.perform(get("/shared-title")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.props.title").value("Pedidos"));
    }

    @Test
    void emptyErrorsSurvivePartialReloadOfAnotherProp() throws Exception {
        mockMvc.perform(get("/h08")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version")
                .header("X-Inertia-Partial-Component", "H08Page")
                .header("X-Inertia-Partial-Data", "other"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.props.other").value("value"))
            .andExpect(jsonPath("$.props.errors").value(equalTo(java.util.Map.of())));
    }

    @Test
    void flashedMessageIsNotMirroredIntoPropsByDefault() throws Exception {
        var session = new org.springframework.mock.web.MockHttpSession();
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/submit")
                .session(session).header("X-Inertia", "true"))
            .andExpect(status().isSeeOther());

        mockMvc.perform(get("/flash").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.flash.message").value("Saved"))
            .andExpect(jsonPath("$.props.message").doesNotExist());
    }
}
