package io.github.diovamny.spring.inertia.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A04.1: {@code forgetFlashed} removes the named flash values, keeps the
 * others and never touches validation errors (which live in
 * {@code page.props.errors}), on both the redirect and render paths.
 */
@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false"
})
@AutoConfigureMockMvc
class ForgetFlashedSpringIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void forgettingOneKeyKeepsTheOtherMessages() throws Exception {
        var session = new org.springframework.mock.web.MockHttpSession();
        mockMvc.perform(post("/flash-many").session(session).header("X-Inertia", "true"))
            .andExpect(status().isSeeOther());

        mockMvc.perform(get("/flash").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.flash.one").value("primero"))
            .andExpect(jsonPath("$.flash.two").value("segundo"))
            .andExpect(jsonPath("$.flash.three").value("tercero"));
    }

    @Test
    void forgettingASingleKeyLeavesTheOtherFlashesIntact() throws Exception {
        var session = new org.springframework.mock.web.MockHttpSession();
        mockMvc.perform(post("/flash-many").session(session).header("X-Inertia", "true"))
            .andExpect(status().isSeeOther());

        // Drop one message while the redirect chain is still pending.
        mockMvc.perform(get("/flash-forget?keys=one").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.flash.one").doesNotExist())
            .andExpect(jsonPath("$.flash.two").value("segundo"))
            .andExpect(jsonPath("$.flash.three").value("tercero"));
    }

    @Test
    void forgettingSeveralKeysAtOnceLeavesTheRest() throws Exception {
        var session = new org.springframework.mock.web.MockHttpSession();
        mockMvc.perform(post("/flash-many").session(session).header("X-Inertia", "true"))
            .andExpect(status().isSeeOther());

        mockMvc.perform(get("/flash-forget?keys=one&keys=three").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.flash.one").doesNotExist())
            .andExpect(jsonPath("$.flash.two").value("segundo"))
            .andExpect(jsonPath("$.flash.three").doesNotExist());
    }

    @Test
    void forgettingAnUnknownKeyKeepsEveryMessage() throws Exception {
        var session = new org.springframework.mock.web.MockHttpSession();
        mockMvc.perform(post("/flash-many").session(session).header("X-Inertia", "true"))
            .andExpect(status().isSeeOther());

        mockMvc.perform(get("/flash-forget?keys=missing").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.flash.one").value("primero"))
            .andExpect(jsonPath("$.flash.two").value("segundo"))
            .andExpect(jsonPath("$.flash.three").value("tercero"));
    }

    @Test
    void validationErrorsAreNotTouchedByForgetting() throws Exception {
        var session = new org.springframework.mock.web.MockHttpSession();
        // An invalid submission flashes its errors; they must land in
        // page.props.errors, never in page.flash.
        mockMvc.perform(post("/form").session(session)
                .header("X-Inertia", "true")
                .header("Referer", "/flash")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\"}"))
            .andExpect(status().isSeeOther());

        mockMvc.perform(get("/flash").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.props.errors.name").exists())
            .andExpect(jsonPath("$.flash.errors").doesNotExist());

        // Forgetting a message key leaves the delivered errors untouched.
        mockMvc.perform(get("/flash-forget?keys=message").session(session)
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.flash.message").doesNotExist());
    }
}
