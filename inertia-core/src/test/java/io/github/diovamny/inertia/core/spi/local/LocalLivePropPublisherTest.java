package io.github.diovamny.inertia.core.spi.local;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.model.LiveChannel;
import io.github.diovamny.inertia.core.model.LivePropEvent;
import io.github.diovamny.inertia.core.spi.LivePropSubscriber;

/**
 * A01: reference publisher behaviours — public and private channels,
 * per-user authorization, X-Socket-Id exclusion, reconnection and unmount
 * hygiene.
 */
class LocalLivePropPublisherTest {

    private LocalLivePropPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new LocalLivePropPublisher();
    }

    /** Recording subscriber; each events entry is one delivery. */
    private static final class Receiver implements LivePropSubscriber {
        private final List<LivePropEvent> events = new ArrayList<>();
        private final List<String> deliveredTo = new ArrayList<>();

        @Override
        public void onEvent(LivePropEvent event, String socketId) {
            events.add(event);
            deliveredTo.add(socketId);
        }

        int deliveries() {
            return events.size();
        }

        LivePropEvent first() {
            return events.get(0);
        }
    }

    @Test
    void publicChannelIsDeliveredWithoutAuthorization() {
        var receiver = new Receiver();
        assertThat(publisher.subscribe(
            LiveChannel.publicChannel("stats"), null, receiver)).isTrue();

        publisher.publish(LivePropEvent.of(LiveChannel.publicChannel("stats"), "StatsUpdated"));

        assertThat(receiver.deliveries()).isEqualTo(1);
        assertThat(receiver.first().event()).isEqualTo("StatsUpdated");
    }

    @Test
    void privateChannelRequiresAuthorization() {
        publisher.setAuthorizer((channel, socketId) -> "orders.42".equals(channel.name()));
        var allowed = new Receiver();
        var denied = new Receiver();

        assertThat(publisher.subscribe(
            LiveChannel.privateChannel("orders.42"), "socket-a", allowed)).isTrue();
        assertThat(publisher.subscribe(
            LiveChannel.privateChannel("orders.7"), "socket-b", denied)).isFalse();

        publisher.publish(LivePropEvent.of(LiveChannel.privateChannel("orders.42"), "OrderUpdated"));

        assertThat(allowed.deliveries()).isEqualTo(1);
        assertThat(denied.deliveries()).isEqualTo(0);
        assertThat(allowed.deliveredTo).containsExactly("socket-a");
    }

    @Test
    void authorizationIsPerConnection() {
        publisher.setAuthorizer((channel, socketId) -> "socket-a".equals(socketId));
        var allowed = new Receiver();
        var denied = new Receiver();

        publisher.subscribe(LiveChannel.privateChannel("orders.42"), "socket-a", allowed);
        publisher.subscribe(LiveChannel.privateChannel("orders.42"), "socket-b", denied);

        publisher.publish(LivePropEvent.of(LiveChannel.privateChannel("orders.42"), "OrderUpdated"));

        assertThat(allowed.deliveries()).isEqualTo(1);
        assertThat(denied.deliveries()).isZero();
    }

    @Test
    void eventIsWithheldFromTheOriginatingConnection() {
        var sender = new Receiver();
        var other = new Receiver();
        publisher.subscribe(LiveChannel.privateChannel("orders.42"), "socket-a", sender);
        publisher.subscribe(LiveChannel.privateChannel("orders.42"), "socket-b", other);

        publisher.publishToOthers(
            LivePropEvent.of(LiveChannel.privateChannel("orders.42"), "OrderUpdated"),
            "socket-a");

        assertThat(sender.deliveries()).isZero();
        assertThat(other.deliveries()).isEqualTo(1);
    }

    @Test
    void unsubscribingOnUnmountRemovesTheListener() {
        var receiver = new Receiver();
        publisher.subscribe(LiveChannel.publicChannel("stats"), "socket-a", receiver);
        assertThat(publisher.subscriptionCount()).isEqualTo(1);

        var removed = publisher.unsubscribe(receiver, "socket-a");
        assertThat(removed).isEqualTo(1);
        assertThat(publisher.subscriptionCount()).isZero();

        publisher.publish(LivePropEvent.of(LiveChannel.publicChannel("stats"), "StatsUpdated"));
        assertThat(receiver.deliveries()).isZero();
    }

    @Test
    void listenersDoNotAccumulateAcrossPageMounts() {
        var receiver = new Receiver();
        for (int i = 0; i < 5; i++) {
            publisher.subscribe(LiveChannel.publicChannel("stats"), "socket-a", receiver);
        }
        // Remounting is idempotent: one subscription, one unmount removes it.
        assertThat(publisher.subscriptionCount()).isEqualTo(1);

        publisher.unsubscribe(receiver, "socket-a");

        publisher.publish(LivePropEvent.of(LiveChannel.publicChannel("stats"), "StatsUpdated"));
        assertThat(receiver.deliveries()).isZero();
    }

    @Test
    void reconnectingTransportGetsExactlyOneDeliveryPerEvent() {
        var receiver = new Receiver();
        publisher.subscribe(LiveChannel.publicChannel("stats"), "socket-a", receiver);

        // Reconnect: unsubscribe, then resubscribe the same receiver.
        publisher.unsubscribe(receiver, "socket-a");
        publisher.subscribe(LiveChannel.publicChannel("stats"), "socket-a", receiver);

        publisher.publish(LivePropEvent.of(LiveChannel.publicChannel("stats"), "StatsUpdated"));

        assertThat(receiver.deliveries()).isEqualTo(1);
    }

    @Test
    void eventsWithAPayloadTravelWithThePayload() {
        var receiver = new Receiver();
        publisher.subscribe(LiveChannel.publicChannel("stats"), null, receiver);

        publisher.publish(LivePropEvent.of(
            LiveChannel.publicChannel("stats"), "StatsUpdated",
            java.util.Map.of("total", 42, "delta", 1)));

        assertThat(receiver.first().payload())
            .isEqualTo(java.util.Map.of("total", 42, "delta", 1));
    }

    @Test
    void onlyTheTargetedChannelReceivesTheEvent() {
        var orders = new Receiver();
        var stats = new Receiver();
        publisher.subscribe(LiveChannel.privateChannel("orders.42"), null, orders);
        publisher.subscribe(LiveChannel.publicChannel("stats"), null, stats);

        publisher.publish(LivePropEvent.of(LiveChannel.privateChannel("orders.42"), "OrderUpdated"));

        assertThat(orders.deliveries()).isEqualTo(1);
        assertThat(stats.deliveries()).isZero();
        assertThat(publisher.activeChannels()).containsExactlyInAnyOrder(
            "private:orders.42", "public:stats");
    }

    @Test
    void invalidEventsAreRejectedEarly() {
        var counter = new AtomicInteger();
        publisher.subscribe(LiveChannel.publicChannel("stats"), null, (e, s) -> counter.incrementAndGet());

        org.junit.jupiter.api.Assertions.assertThrows(
            RuntimeException.class,
            () -> new LivePropEvent(LiveChannel.publicChannel("stats"), "  "));
        org.junit.jupiter.api.Assertions.assertThrows(
            RuntimeException.class,
            () -> new LivePropEvent(null, "StatsUpdated"));
        org.junit.jupiter.api.Assertions.assertThrows(
            RuntimeException.class,
            () -> new LivePropEvent(
                LiveChannel.publicChannel("stats"), "StatsUpdated", new Object()));

        assertThat(counter).hasValue(0);
    }
}
