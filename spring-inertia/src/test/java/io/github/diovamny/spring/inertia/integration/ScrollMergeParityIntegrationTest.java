package io.github.diovamny.spring.inertia.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A02.2 / A02.3: scroll merge labels, identity preservation across pages and
 * the reset contract, plus append/prepend/deep/matchOn declared on one prop.
 */
@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false"
})
@AutoConfigureMockMvc
class ScrollMergeParityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    // ---------- A02.2: successive pages, repeated identity ----------

    @Test
    void firstScrollPageEmitsMergeLabelsAndMatchFields() throws Exception {
        mockMvc.perform(get("/scroll-append?page=1")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.props.contacts.data").isArray())
            .andExpect(jsonPath("$.props.contacts.data[0].id").value(1))
            .andExpect(jsonPath("$.props.contacts.data[1].id").value(2))
            // The merge label is scoped to the data wrapper, not the root.
            .andExpect(jsonPath("$.mergeProps").value(org.hamcrest.Matchers
                .hasItem("contacts.data")))
            .andExpect(jsonPath("$.matchPropsOn").value(org.hamcrest.Matchers
                .hasItem("contacts.data.id")))
            .andExpect(jsonPath("$.scrollProps.contacts.reset").value(false));
    }

    @Test
    void nextScrollPageKeepsLabelsSoTheClientMergesByIdentity() throws Exception {
        mockMvc.perform(get("/scroll-append?page=2")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            // id 2 appears again: the client must update it in place (matchOn),
            // not append a duplicate entry.
            .andExpect(jsonPath("$.props.contacts.data[0].id").value(2))
            .andExpect(jsonPath("$.props.contacts.data[1].id").value(3))
            .andExpect(jsonPath("$.mergeProps").value(org.hamcrest.Matchers
                .hasItem("contacts.data")))
            .andExpect(jsonPath("$.matchPropsOn").value(org.hamcrest.Matchers
                .hasItem("contacts.data.id")))
            .andExpect(jsonPath("$.scrollProps.contacts.reset").value(false));
    }

    // ---------- A02.3: reset ----------

    @Test
    void resetDropsMergeLabelsAndFlagsTheScrollProp() throws Exception {
        mockMvc.perform(get("/scroll-reset")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version")
                .header("X-Inertia-Partial-Component", "ScrollPage")
                .header("X-Inertia-Partial-Data", "contacts")
                .header("X-Inertia-Reset", "contacts"))
            .andExpect(status().isOk())
            // The server sends only the fresh item; the client replaces the
            // whole list with it instead of merging the stale value.
            .andExpect(jsonPath("$.props.contacts.data").isArray())
            .andExpect(jsonPath("$.props.contacts.data[0].id").value(10))
            .andExpect(jsonPath("$.scrollProps.contacts.reset").value(true))
            // Merge labels are pruned so nothing from the old list survives.
            .andExpect(jsonPath("$.mergeProps").doesNotExist())
            .andExpect(jsonPath("$.matchPropsOn").doesNotExist());
    }

    @Test
    void withoutResetHeaderTheMergeLabelsSurvive() throws Exception {
        mockMvc.perform(get("/scroll-reset")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version")
                .header("X-Inertia-Partial-Component", "ScrollPage")
                .header("X-Inertia-Partial-Data", "contacts"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.scrollProps.contacts.reset").value(false))
            .andExpect(jsonPath("$.mergeProps").value(org.hamcrest.Matchers
                .hasItem("contacts.data")))
            .andExpect(jsonPath("$.matchPropsOn").value(org.hamcrest.Matchers
                .hasItem("contacts.data.id")));
    }

    // ---------- combined merge plan ----------

    @Test
    void appendPrependDeepAndMatchOnAreDeclaredTogether() throws Exception {
        mockMvc.perform(get("/merge-plan")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.props.posts.data[0].id").value(1))
            .andExpect(jsonPath("$.mergeProps").value(org.hamcrest.Matchers
                .hasItem("posts.data")))
            .andExpect(jsonPath("$.prependProps").value(org.hamcrest.Matchers
                .hasItem("posts.pinned")))
            .andExpect(jsonPath("$.deepMergeProps").value(org.hamcrest.Matchers
                .hasItem("posts.meta")))
            .andExpect(jsonPath("$.matchPropsOn").value(org.hamcrest.Matchers
                .hasItems("posts.data.id", "posts.pinned.id")));
    }
}
