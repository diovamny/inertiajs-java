package io.github.diovamny.spring.inertia.integration;

import static io.github.diovamny.spring.inertia.testing.InertiaResultMatchers.inertia;
import static org.hamcrest.Matchers.equalTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false"
})
@AutoConfigureMockMvc
class SocketIdIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void socketIdIsExposedToThePageForBroadcastIntegrations() throws Exception {
        mockMvc.perform(get("/socket-id")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version")
                .header("X-Socket-Id", "socket-42"))
            .andExpect(status().isOk())
            .andExpect(inertia().prop("socketId", equalTo("socket-42")));
    }
}
