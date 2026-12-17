package io.github.diovamny.inertia.core.protocol;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Framework-free policy that splits drained flash data into the three
 * wire destinations used by the protocol:
 *
 * <ul>
 *   <li>{@code page.flash}: temporary messages, cleared by the client when
 *       history entries are restored (H03);</li>
 *   <li>{@code page.props.errors}: validation errors, which are permanent for
 *       the visit and must survive partial reloads (H08);</li>
 *   <li>{@code page.props}: an optional legacy mirror of messages, disabled
 *       by default and only enabled through an explicit compatibility flag.</li>
 * </ul>
 *
 * <p>Both adapters call this policy before emitting the page so that Spring
 * MVC, Quarkus REST and Quarkus Reactive Routes project flash identically.</p>
 */
public final class FlashPolicy {

    private FlashPolicy() {
    }

    /**
     * The three wire projections of a drained flash map.
     *
     * @param pageFlash     messages for {@code page.flash}; {@code null} when empty
     * @param flashedErrors validation errors for {@code page.props.errors};
     *                     {@code null} when none were flashed
     * @param mirroredProps legacy flat mirror of messages; always empty when
     *                      the compatibility flag is off
     */
    public record Projection(Map<String, Object> pageFlash,
                             Map<String, Object> flashedErrors,
                             Map<String, Object> mirroredProps) {
    }

    /**
     * Split the drained flash values. The allowlist never silently drops
     * validation errors: {@code errors} is always projected into props.
     *
     * @param drained     the drained flash store contents
     * @param allowed     configured allowlist; empty means "all keys"
     * @param mirrorProps legacy flat copy of messages in {@code page.props}
     * @return the projection
     */
    public static Projection project(Map<String, Object> drained, Set<String> allowed, boolean mirrorProps) {
        if (drained == null || drained.isEmpty()) {
            return new Projection(null, null, Map.of());
        }
        var target = filterAllowed(drained, allowed);
        if (target.isEmpty()) {
            return new Projection(null, null, Map.of());
        }

        Map<String, Object> messages = new LinkedHashMap<>(target);
        Object rawErrors = messages.remove("errors");
        Map<String, Object> errors = rawErrors instanceof Map<?, ?> map
            ? copyOf(map)
            : null;

        Map<String, Object> mirrored = new LinkedHashMap<>();
        if (mirrorProps) {
            mirrored.putAll(messages);
        }
        // Null-tolerant: a flashed value may legitimately be null and
        // Map.copyOf would reject it (H02/H03 parity).
        return new Projection(
            messages.isEmpty() ? null : java.util.Collections.unmodifiableMap(messages),
            errors,
            java.util.Collections.unmodifiableMap(mirrored));
    }

    /**
     * Apply the configured flash-key allowlist. {@code errors} is exempt so a
     * configured allowlist cannot accidentally drop validation errors.
     */
    public static Map<String, Object> filterAllowed(Map<String, Object> drained, Set<String> allowed) {
        if (allowed == null || allowed.isEmpty()) {
            return copyOf(drained);
        }
        var filtered = new LinkedHashMap<String, Object>();
        for (var key : allowed) {
            if (drained.containsKey(key)) {
                filtered.put(key, drained.get(key));
            }
        }
        // Validation errors are never dropped by an allowlist.
        if (drained.containsKey("errors")) {
            filtered.put("errors", drained.get("errors"));
        }
        return filtered;
    }

    /**
     * Restore a snapshot captured before a bodyless response (304 or an
     * empty-200 conversion) without clobbering flash written by a later,
     * concurrent operation: only keys still absent are restored.
     */
    public static Map<String, Object> restoreMerge(Map<String, Object> current, Map<String, Object> snapshot) {
        var merged = new LinkedHashMap<String, Object>();
        if (current != null) {
            merged.putAll(current);
        }
        if (snapshot != null) {
            snapshot.forEach(merged::putIfAbsent);
        }
        return merged;
    }

    private static Map<String, Object> copyOf(Map<?, ?> source) {
        var copy = new LinkedHashMap<String, Object>();
        for (var entry : source.entrySet()) {
            if (entry.getKey() instanceof String key) {
                copy.put(key, entry.getValue());
            }
        }
        return copy;
    }
}
