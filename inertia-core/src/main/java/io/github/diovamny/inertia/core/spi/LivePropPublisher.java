package io.github.diovamny.inertia.core.spi;

import io.github.diovamny.inertia.core.model.LivePropEvent;

/**
 * Application-facing publisher of live-prop events.
 *
 * <p>An implementation broadcasts {@link LivePropEvent}s to whatever
 * intermediary the application uses (a local in-JVM bus, Redis, a Pusher
 * compatible broker, ...). The core deliberately declares no dependency on
 * any of them: applications register an implementation of this interface and
 * every other part of the adapter keeps working.</p>
 *
 * <p>Publishing never resolves props and never renders a page: it only
 * delivers the event, and each connected client reacts by requesting the
 * reload the official client deems appropriate.</p>
 */
public interface LivePropPublisher {

    /**
     * Broadcast an event to every authorized subscriber of its channel.
     *
     * @param event the event to broadcast
     */
    void publish(LivePropEvent event);

    /**
     * Broadcast an event withholding it from the connection that caused the
     * change (identified by {@code X-Socket-Id}).
     *
     * @param event   the event to broadcast
     * @param socketId the originating socket id, or {@code null} for everyone
     */
    default void publishToOthers(LivePropEvent event, String socketId) {
        if (event == null) {
            return;
        }
        if (socketId == null || socketId.isBlank()) {
            publish(event);
            return;
        }
        publish(io.github.diovamny.inertia.core.model.LivePropEvent.toOthers(
            event.channel(), event.event(), event.payload(), socketId));
    }
}
