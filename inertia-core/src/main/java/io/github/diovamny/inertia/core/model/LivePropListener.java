package io.github.diovamny.inertia.core.model;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Listener attached to a live-prop channel and the events it reacts to.
 *
 * <p>Pure wire data: it carries only the channel and event names consumed by
 * the client. Server-side resolvers never live here.</p>
 *
 * <p>Validation (A-04): {@code channel} and {@code events} must not be
 * {@code null}; {@code events} must not be empty; entries must not be null,
 * blank or duplicated. The list is copied immutably and keeps deterministic
 * (insertion) order with duplicates removed.</p>
 *
 * @param channel the broadcast channel
 * @param events  the event names that trigger a live update
 */
public record LivePropListener(LiveChannel channel, List<String> events) {

    /**
     * Convenience constructor with varargs events.
     *
     * @param channel the broadcast channel
     * @param events  the event names that trigger a live update
     */
    public LivePropListener(LiveChannel channel, String... events) {
        this(channel, java.util.List.of(events));
    }

    public LivePropListener(LiveChannel channel, List<String> events) {
        if (channel == null) {
            throw new InertiaConfigurationException("LivePropListener channel must not be null");
        }
        if (events == null) {
            throw new InertiaConfigurationException("LivePropListener events must not be null");
        }
        if (events.isEmpty()) {
            throw new InertiaConfigurationException("LivePropListener events must not be empty");
        }
        var seen = new LinkedHashSet<String>();
        for (var event : events) {
            if (event == null || event.isBlank()) {
                throw new InertiaConfigurationException(
                    "LivePropListener events must not contain null or blank entries");
            }
            if (!seen.add(event)) {
                throw new InertiaConfigurationException(
                    "LivePropListener events must not contain duplicates: " + event);
            }
        }
        this.channel = channel;
        this.events = java.util.List.copyOf(events);
    }
}
