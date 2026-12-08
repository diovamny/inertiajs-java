package io.github.diovamny.inertia.core.protocol;

import java.util.Set;

/**
 * Single source of truth for live-prop selection during partial reloads.
 *
 * <p>Both adapters delegate here so a live resolver is invoked under the same
 * conditions regardless of transport.</p>
 *
 * <p>Rules:</p>
 * <ul>
 *   <li>No partial component, or a component mismatch, means a full visit and
 *       selects every key.</li>
 *   <li>A matching component with empty {@code only} and empty {@code except}
 *       selects every key.</li>
 *   <li>{@code except} excludes the key itself and any descendant of an
 *       excluded path.</li>
 *   <li>Non-empty {@code only} selects a key only when a requested path is the
 *       key, a descendant of the key, or an ancestor of the key, and that path
 *       is not cancelled by {@code except} on itself or an ancestor.</li>
 * </ul>
 */
public final class LivePropSelection {

    private LivePropSelection() {
    }

    /**
     * Whether a live prop should be resolved for this request.
     *
     * @param key the live-prop key
     * @param component the page component
     * @param partialComponent the requested partial component, or {@code null}
     * @param only the {@code X-Inertia-Partial-Data} paths
     * @param except the {@code X-Inertia-Partial-Except} paths
     * @return {@code true} when the resolver must run
     */
    public static boolean isSelected(String key, String component, String partialComponent,
            Set<String> only, Set<String> except) {
        if (key == null) {
            return false;
        }
        if (partialComponent == null || !partialComponent.equals(component)) {
            return true;
        }
        var exclusions = except == null ? Set.<String>of() : except;
        if (isExcluded(key, exclusions)) {
            return false;
        }
        var selections = only == null ? Set.<String>of() : only;
        if (selections.isEmpty()) {
            return true;
        }
        for (var path : selections) {
            if (path == null) {
                continue;
            }
            var related = path.equals(key)
                || path.startsWith(key + ".")
                || key.startsWith(path + ".");
            if (related && !isCancelled(path, exclusions)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isExcluded(String key, Set<String> except) {
        for (var path : except) {
            if (path != null && (path.equals(key) || key.startsWith(path + "."))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isCancelled(String path, Set<String> except) {
        for (var exclusion : except) {
            if (exclusion != null
                    && (exclusion.equals(path) || path.startsWith(exclusion + "."))) {
                return true;
            }
        }
        return false;
    }
}
