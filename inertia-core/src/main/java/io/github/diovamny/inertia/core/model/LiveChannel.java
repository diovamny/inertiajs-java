package io.github.diovamny.inertia.core.model;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Broadcast channel of a live prop.
 *
 * <p>Pure wire data: it carries only the channel name, type and optional
 * {@code params} consumed by the client. Server-side resolvers never live
 * here.</p>
 *
 * <p>Validation (A-04): {@code name} and {@code type} must not be {@code null},
 * blank, contain control characters, or have leading/trailing whitespace.
 * {@code params} is optional; when present it must be a JSON-compatible
 * {@code Map<String, Object>} with string keys, finite numbers, no cyclic
 * references, and is defensively copied and exposed immutably.</p>
 *
 * <p>The standard types are {@code public}, {@code private}, {@code presence}
 * and {@code encrypted-private}, but custom non-empty printable types are
 * accepted as-is (no closed enum, no normalization). A channel is identified
 * by {@code type + name}.</p>
 *
 * @param name  the channel name (for example {@code orders.1})
 * @param type  the channel visibility: {@code public}, {@code private} or
 *              {@code presence}
 * @param params optional channel parameters, {@code null} when absent
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LiveChannel(String name, String type, Map<String, Object> params) {

    private static final Pattern CONTROL = Pattern.compile("\\p{C}");

    /**
     * Create a public channel.
     *
     * @param name the channel name
     * @return the public channel
     */
    public static LiveChannel publicChannel(String name) {
        return new LiveChannel(name, "public", null);
    }

    /**
     * Create a private channel.
     *
     * @param name the channel name
     * @return the private channel
     */
    public static LiveChannel privateChannel(String name) {
        return new LiveChannel(name, "private", null);
    }

    /**
     * Create a presence channel.
     *
     * @param name the channel name
     * @return the presence channel
     */
    public static LiveChannel presence(String name) {
        return new LiveChannel(name, "presence", null);
    }

    /**
     * Create an encrypted private channel (Inertia v3.11).
     *
     * @param name the channel name
     * @return the encrypted-private channel
     */
    public static LiveChannel encryptedPrivate(String name) {
        return new LiveChannel(name, "encrypted-private", null);
    }

    /**
     * Create a channel with optional params.
     *
     * @param name   the channel name
     * @param type   the channel visibility
     * @param params optional channel parameters, {@code null} when absent
     * @return the channel
     */
    public static LiveChannel of(String name, String type, Map<String, Object> params) {
        return new LiveChannel(name, type, params);
    }

    /**
     * Resolve {@code {placeholder}} segments of a channel template.
     *
     * @param template channel name, e.g. {@code orders.{orderId}}
     * @param values placeholder values
     * @return the resolved channel name
     */
    public static String resolve(String template, Map<String, ?> values) {
        if (template == null) {
            return null;
        }
        var result = template;
        if (values != null) {
            for (var entry : values.entrySet()) {
                result = result.replace("{" + entry.getKey() + "}",
                    entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
            }
        }
        return result;
    }

    /**
     * Channel identity used to detect duplicate {@code type + name}
     * registrations with conflicting {@code params}.
     *
     * @return {@code type:name}
     */
    public String identity() {
        return type + ":" + name;
    }

    public LiveChannel(String name, String type, Map<String, Object> params) {
        if (name == null || name.isBlank()) {
            throw new InertiaConfigurationException("Live channel name must not be null or blank");
        }
        if (type == null || type.isBlank()) {
            throw new InertiaConfigurationException("Live channel type must not be null or blank");
        }
        if (!name.equals(name.trim()) || !type.equals(type.trim())) {
            throw new InertiaConfigurationException(
                "Live channel name and type must not have leading or trailing whitespace");
        }
        if (CONTROL.matcher(name).find() || CONTROL.matcher(type).find()) {
            throw new InertiaConfigurationException(
                "Live channel name and type must not contain control characters");
        }
        this.name = name;
        this.type = type;
        this.params = params == null ? null : immutableParams(params);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> immutableParams(Map<String, Object> params) {
        var copy = new java.util.LinkedHashMap<String, Object>();
        // Inspect the map through a wildcard view so a non-String key is
        // reported as a configuration error instead of a synthetic
        // ClassCastException emitted when reading Entry<K, V>.getKey().
        Map<?, ?> generic = params;
        for (var entry : generic.entrySet()) {
            Object key = entry.getKey();
            if (!(key instanceof String)) {
                throw new InertiaConfigurationException(
                    "Live channel params keys must be strings, got: "
                        + (key == null ? "null" : key.getClass().getName()));
            }
            copy.put((String) key, deepCopy(entry.getValue(), new java.util.IdentityHashMap<>()));
        }
        return java.util.Collections.unmodifiableMap(copy);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object deepCopy(Object value, java.util.IdentityHashMap<Object, Object> seen) {
        if (value == null) {
            return null;
        }
        if (seen.containsKey(value)) {
            throw new InertiaConfigurationException(
                "Live channel params contain a cyclic reference");
        }
        seen.put(value, value);
        try {
            if (value instanceof Map<?, ?> map) {
                var result = new java.util.LinkedHashMap<String, Object>();
                for (var e : map.entrySet()) {
                    if (!(e.getKey() instanceof String)) {
                        throw new InertiaConfigurationException(
                            "Live channel params keys must be strings");
                    }
                    result.put((String) e.getKey(), deepCopy(e.getValue(), seen));
                }
                return java.util.Collections.unmodifiableMap(result);
            }
            if (value instanceof List<?> list) {
                var result = new java.util.ArrayList<Object>();
                for (var item : list) {
                    result.add(deepCopy(item, seen));
                }
                return java.util.Collections.unmodifiableList(result);
            }
            if (value.getClass().isArray()) {
                var length = java.lang.reflect.Array.getLength(value);
                var result = new java.util.ArrayList<Object>();
                for (var i = 0; i < length; i++) {
                    result.add(deepCopy(java.lang.reflect.Array.get(value, i), seen));
                }
                return java.util.Collections.unmodifiableList(result);
            }
            // Scalars: String, Boolean, Number (must be finite)
            if (value instanceof Number number) {
                var doubleValue = number.doubleValue();
                if (Double.isNaN(doubleValue) || Double.isInfinite(doubleValue)) {
                    throw new InertiaConfigurationException(
                        "Live channel params must not contain non-finite numbers");
                }
            }
            if (!(value instanceof String || value instanceof Boolean || value instanceof Number)) {
                throw new InertiaConfigurationException(
                    "Live channel params value is not JSON-compatible: " + value.getClass().getName());
            }
            return value;
        } finally {
            seen.remove(value);
        }
    }
}
