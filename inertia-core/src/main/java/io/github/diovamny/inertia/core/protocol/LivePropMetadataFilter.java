package io.github.diovamny.inertia.core.protocol;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import io.github.diovamny.inertia.core.model.LivePropMetadata;

/**
 * Single policy for pruning {@code liveProps} wire metadata on matching
 * partial reloads, shared by both adapters (P1-3).
 *
 * <p>Rules:</p>
 * <ul>
 *   <li>Full visit or component mismatch: emit metadata for every reachable
 *       live prop, including {@code deferred + live}, even when the value is
 *       absent from {@code page.props}.</li>
 *   <li>Matching partial reload: emit metadata for keys selected by the
 *       partial filter; keys whose processing bypassed the filter because a
 *       parent was resolved ({@code parentWasResolved}); keys whose provider
 *       returned an object/map whose descendants are resolved as part of the
 *       parent; plus {@code AlwaysProp}. Unselected previous client
 *       subscriptions are left untouched (server doesn't emit them; client
 *       merges).</li>
 *   <li>Metadata is never pruned by presence/absence of a value in
 *       {@code page.props}; never emit empty metadata just because a value
 *       was omitted.</li>
 *   <li>{@code except} cancels {@code only}; {@code except} excludes the key
 *       itself and any descendant.</li>
 * </ul>
 */
public final class LivePropMetadataFilter {

    private LivePropMetadataFilter() {
    }

    /**
     * Filter live-prop metadata for the current visit.
     *
     * @param metadata          live props registered for this render
     * @param component         resolved page component
     * @param matchingPartial   whether this is a matching partial reload
     * @param only              {@code X-Inertia-Partial-Data} paths (matching partial)
     * @param except            {@code X-Inertia-Partial-Except} paths (matching partial)
     * @param parentWasResolved keys whose processing bypassed the filter because a parent resolved
     * @param alwaysKeys        keys registered as always-included props
     * @return filtered live metadata, in registration order
     */
    public static Map<String, LivePropMetadata> filter(
            Map<String, LivePropMetadata> metadata,
            String component,
            boolean matchingPartial,
            Set<String> only,
            Set<String> except,
            Set<String> parentWasResolved,
            Set<String> alwaysKeys) {
        if (metadata == null || metadata.isEmpty()) {
            return Map.of();
        }
        if (!matchingPartial) {
            return new LinkedHashMap<>(metadata);   // full / mismatch: all reachable
        }
        var onlyKeys = only == null ? Set.<String>of() : only;
        var exclusions = except == null ? Set.<String>of() : except;
        var resolvedParents = parentWasResolved == null ? Set.<String>of() : parentWasResolved;
        var always = alwaysKeys == null ? Set.<String>of() : alwaysKeys;

        var result = new LinkedHashMap<String, LivePropMetadata>();
        // `LivePropSelection` needs a non-null partialComponent to test matching;
        // matchingPartial already encodes component match, pass component.
        for (var entry : metadata.entrySet()) {
            var key = entry.getKey();
            if (key == null) continue;
            boolean selected = LivePropSelection.isSelected(
                key, component, component, onlyKeys, exclusions);
            boolean include = selected
                || resolvedParents.contains(key)
                || always.contains(key);
            if (include) {
                result.put(key, entry.getValue());
            }
        }
        return result;
    }
}
