package io.github.diovamny.inertia.core.model;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A live-prop broadcast event produced by the application server.
 *
 * <p>This is the typed counterpart of the wire data declared on
 * {@link LivePropListener}: a publisher targets one
 * {@link LiveChannel} with one event name and a JSON-compatible
 * {@code payload}. The official client reacts by reloading the props that
 * listen to that channel/event pair, so the payload is optional: an
 * auto-generated partial reload is enough when the server can re-read the
 * value.</p>
 *
 * <p>The originating connection can be excluded with {@code exceptSocketId}
 * (the {@code X-Socket-Id} the client echoes on the very request that
 * produced the change), so it does not refresh data it already knows.</p>
 *
 * @param channel       the target channel (identity is {@code type + name})
 * @param event         the event name, matched against listener events
 * @param payload       optional JSON-compatible payload, or {@code null}
 * @param exceptSocketId identifier of the connection that caused the change,
 *                      or {@code null} to deliver to everyone
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LivePropEvent(
    LiveChannel channel,
    String event,
    Object payload,
    String exceptSocketId
) {

    /**
     * Validate and normalize an event. The payload is deep-copied and must be
     * JSON-compatible, reusing the same rules as {@link LiveChannel} params.
     */
    public LivePropEvent {
        if (channel == null) {
            throw new io.github.diovamny.inertia.core.model.InertiaConfigurationException(
                "LivePropEvent channel must not be null");
        }
        if (event == null || event.isBlank()) {
            throw new io.github.diovamny.inertia.core.model.InertiaConfigurationException(
                "LivePropEvent event must not be null or blank");
        }
        payload = payload == null ? null : copyPayload(payload);
    }

    /** Create an event without a payload (the client re-reads the prop). */
    public LivePropEvent(LiveChannel channel, String event) {
        this(channel, event, null, null);
    }

    /** Create an event carrying a JSON-compatible payload. */
    public LivePropEvent(LiveChannel channel, String event, Object payload) {
        this(channel, event, payload, null);
    }

    /** Create an event without a payload (the client re-reads the prop). */
    public static LivePropEvent of(LiveChannel channel, String event) {
        return new LivePropEvent(channel, event, null, null);
    }

    /** Create an event carrying a JSON-compatible payload. */
    public static LivePropEvent of(LiveChannel channel, String event, Object payload) {
        return new LivePropEvent(channel, event, payload, null);
    }

    /** Create an event excluded from the originating connection. */
    public static LivePropEvent toOthers(LiveChannel channel, String event,
            Object payload, String socketId) {
        return new LivePropEvent(channel, event, payload,
            socketId == null || socketId.isBlank() ? null : socketId);
    }

    /** Whether this event must be withheld from the given socket id. */
    public boolean excludes(String socketId) {
        return exceptSocketId != null && exceptSocketId.equals(socketId);
    }

    /** Channel identity ({@code type:name}) used for subscription matching. */
    public String channelIdentity() {
        return channel.identity();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object copyPayload(Object value) {
        if (value instanceof Map<?, ?> map) {
            var result = new LinkedHashMap<String, Object>();
            for (var entry : map.entrySet()) {
                Object key = entry.getKey();
                if (!(key instanceof String)) {
                    throw new InertiaConfigurationException(
                        "LivePropEvent payload map keys must be strings, got "
                            + (key == null ? "null" : key.getClass().getName()));
                }
                result.put((String) key, copyPayload(entry.getValue()));
            }
            return java.util.Collections.unmodifiableMap(result);
        }
        if (value instanceof java.util.List<?> list) {
            var result = new java.util.ArrayList<Object>();
            for (var item : list) {
                result.add(copyPayload(item));
            }
            return java.util.Collections.unmodifiableList(result);
        }
        if (value != null && value.getClass().isArray()) {
            var result = new java.util.ArrayList<Object>();
            int length = java.lang.reflect.Array.getLength(value);
            for (int i = 0; i < length; i++) {
                result.add(copyPayload(java.lang.reflect.Array.get(value, i)));
            }
            return java.util.Collections.unmodifiableList(result);
        }
        if (value instanceof Number number) {
            double asDouble = number.doubleValue();
            if (Double.isNaN(asDouble) || Double.isInfinite(asDouble)) {
                throw new InertiaConfigurationException(
                    "LivePropEvent payload must not contain non-finite numbers");
            }
        }
        if (value != null
                && !(value instanceof String || value instanceof Boolean || value instanceof Number)) {
            throw new InertiaConfigurationException(
                "LivePropEvent payload is not JSON-compatible: " + value.getClass().getName());
        }
        return value;
    }
}
