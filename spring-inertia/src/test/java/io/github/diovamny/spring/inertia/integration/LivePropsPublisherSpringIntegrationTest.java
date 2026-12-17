package io.github.diovamny.spring.inertia.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import io.github.diovamny.inertia.core.model.LiveChannel;
import io.github.diovamny.inertia.core.model.LivePropEvent;
import io.github.diovamny.inertia.core.spi.LivePropPublisher;
import io.github.diovamny.inertia.core.spi.LivePropSubscriber;
import io.github.diovamny.inertia.core.spi.local.LocalLivePropPublisher;

/**
 * A01: a real server-published event reaches a subscribed transport, with no
 * manual client router call involved. The publisher under test is the
 * dependency-free reference bus the adapter registers by default, so no
 * external intermediary is required.
 */
@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false"
})
@AutoConfigureMockMvc
class LivePropsPublisherSpringIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LivePropPublisher publisher;

    private final List<LivePropEvent> delivered = new ArrayList<>();
    private final List<String> deliveredSockets = new ArrayList<>();

    @BeforeEach
    void subscribeTransport() {
        TestController.publishedEvents.clear();
        delivered.clear();
        deliveredSockets.clear();
        if (publisher instanceof LocalLivePropPublisher local) {
            local.clear();
            local.subscribe(LiveChannel.privateChannel("orders.1"), "socket-other",
                (event, socketId) -> {
                    delivered.add(event);
                    deliveredSockets.add(socketId);
                });
        }
    }

    @Test
    void serverPublishedEventReachesTheSubscribedTransport() throws Exception {
        mockMvc.perform(post("/live-publish")
                .header("X-Inertia", "true")
                .header("X-Socket-Id", "socket-origin"))
            .andExpect(status().isSeeOther());

        assertThat(publisher).isInstanceOf(LocalLivePropPublisher.class);
        assertThat(delivered)
            .hasSize(1)
            .allSatisfy(event -> {
                assertThat(event.event()).isEqualTo("OrderUpdated");
                assertThat(event.channelIdentity()).isEqualTo("private:orders.1");
                assertThat(event.exceptSocketId()).isEqualTo("socket-origin");
            });
        // The originating connection is excluded, other connections receive it.
        assertThat(deliveredSockets).containsExactly("socket-other");
    }

    @Test
    void pageVisitStillAdvertisesTheLiveSubscription() throws Exception {
        mockMvc.perform(get("/live")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.liveProps.order.listeners[0].channel.name").value("orders.1"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.liveProps.order.listeners[0].events[0]").value("OrderUpdated"));
    }
}