package io.github.diovamny.inertia.core.spi;

import io.github.diovamny.inertia.core.model.LivePropEvent;

/**
 * Transport-side subscription callback of a live-prop event.
 *
 * <p>The application's transport layer (WebSocket, SSE, a broker listener)
 * registers subscribers on the {@link LivePropPublisher} implementation and
 * forwards each delivered event to the connected clients it owns.</p>
 */
@FunctionalInterface
public interface LivePropSubscriber {

    /**
     * Deliver an event to the subscriber's connections.
     *
     * @param event   the delivered event (never {@code null})
     * @param socketId the socket id of the receiving connection, or
     *                 {@code null} when the transport does not track it
     */
    void onEvent(LivePropEvent event, String socketId);
}
