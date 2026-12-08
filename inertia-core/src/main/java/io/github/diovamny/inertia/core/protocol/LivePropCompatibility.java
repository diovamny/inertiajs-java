package io.github.diovamny.inertia.core.protocol;

import java.util.Collection;
import java.util.Set;

import io.github.diovamny.inertia.core.model.InertiaConfigurationException;

/**
 * Validation of mutually exclusive prop capabilities.
 *
 * <p>{@code live} cannot be combined with any of {@code merge},
 * {@code prepend}, {@code deepMerge}, {@code matchOn},
 * {@code mergeable/applyMergePlan} or {@code scroll}, in either call order.
 * {@code live + deferred} remains allowed.</p>
 */
public final class LivePropCompatibility {

    private LivePropCompatibility() {
    }

    /**
     * Validate a single live key against the merge-like paths and scroll keys
     * already registered for the request.
     *
     * @param liveKey the live-prop key
     * @param mergeLikePaths merge/prepend/deepMerge/matchOn paths
     * @param scrollKeys scroll-prop keys
     * @throws InertiaConfigurationException when the capabilities conflict
     */
    public static void assertCompatible(String liveKey, Collection<String> mergeLikePaths,
            Collection<String> scrollKeys) {
        if (liveKey == null) {
            return;
        }
        for (var path : safe(mergeLikePaths)) {
            if (related(liveKey, path)) {
                throw conflict(liveKey, path, "merge");
            }
        }
        for (var key : safe(scrollKeys)) {
            if (related(liveKey, key)) {
                throw conflict(liveKey, key, "scroll");
            }
        }
    }

    /**
     * Validate every live key against the merge-like paths and scroll keys.
     *
     * @param liveKeys the live-prop keys
     * @param mergeLikePaths merge/prepend/deepMerge/matchOn paths
     * @param scrollKeys scroll-prop keys
     * @throws InertiaConfigurationException when any capabilities conflict
     */
    public static void assertAllCompatible(Collection<String> liveKeys,
            Collection<String> mergeLikePaths, Collection<String> scrollKeys) {
        for (var liveKey : safe(liveKeys)) {
            assertCompatible(liveKey, mergeLikePaths, scrollKeys);
        }
    }

    /**
     * Whether two prop paths refer to the same value (equal, ancestor or
     * descendant).
     *
     * @param left first path
     * @param right second path
     * @return {@code true} when the paths overlap
     */
    public static boolean related(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        return left.equals(right)
            || left.startsWith(right + ".")
            || right.startsWith(left + ".");
    }

    private static Collection<String> safe(Collection<String> values) {
        return values == null ? Set.of() : values;
    }

    private static InertiaConfigurationException conflict(String liveKey, String other,
            String capability) {
        return new InertiaConfigurationException(
            "Prop '" + liveKey + "' is configured as live and also as " + capability
                + " ('" + other + "'). live cannot be combined with merge, prepend, "
                + "deepMerge, matchOn or scroll.");
    }
}
