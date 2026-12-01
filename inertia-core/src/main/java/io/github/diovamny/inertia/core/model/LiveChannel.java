package io.github.diovamny.inertia.core.model;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Broadcast channel of a live prop.
 *
 * <p>Pure wire data: it carries only the channel name and type consumed by
 * the client. Server-side resolvers never live here.</p>
 *
 * @param name the channel name (for example {@code orders.1})
 * @param type the channel visibility: {@code public}, {@code private} or
 *             {@code presence}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LiveChannel(String name, String type) {

    /**
     * Create a public channel.
     *
     * @param name the channel name
     * @return the public channel
     */
    public static LiveChannel publicChannel(String name) {
        return new LiveChannel(name, "public");
    }

    /**
     * Create a private channel.
     *
     * @param name the channel name
     * @return the private channel
     */
    public static LiveChannel privateChannel(String name) {
        return new LiveChannel(name, "private");
    }

    /**
     * Create a presence channel.
     *
     * @param name the channel name
     * @return the presence channel
     */
    public static LiveChannel presence(String name) {
        return new LiveChannel(name, "presence");
    }

    /**
     * Create an encrypted private channel (Inertia v3.11).
     *
     * @param name the channel name
     * @return the encrypted-private channel
     */
    public static LiveChannel encryptedPrivate(String name) {
        return new LiveChannel(name, "encrypted-private");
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
}
