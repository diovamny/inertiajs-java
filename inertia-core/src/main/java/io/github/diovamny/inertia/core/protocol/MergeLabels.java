package io.github.diovamny.inertia.core.protocol;

import java.util.List;
import java.util.Set;

/**
 * Merge/reset label decisions (protocol: merging props, resetting props).
 *
 * <p>A reset prop is re-resolved and returned unlabeled so the client
 * replaces instead of merging: resetting a parent ({@code contacts}) also
 * prunes its dotted descendants ({@code contacts.data}). Scroll/once
 * resolution stays in the adapters (intent handling, TTL clocks and drain
 * semantics diverge); only the shared set operations live here.</p>
 */
public final class MergeLabels {

    private MergeLabels() {
    }

    /**
     * Parse the {@code X-Inertia-Reset} header into an ordered set.
     *
     * @param raw the raw header value, if any
     * @return the reset paths, empty when the header is absent
     */
    public static Set<String> resetSet(String raw) {
        return PartialFilter.parseCsv(raw);
    }

    /**
     * Drop reset keys from a merge metadata list. Never mutates the input:
     * callers pass a copy when they need an updated list.
     *
     * @param keys the labeled prop paths
     * @param reset the reset paths
     * @return the surviving labels, in order
     */
    public static List<String> pruneReset(List<String> keys, Set<String> reset) {
        if (reset == null || reset.isEmpty()) {
            return keys;
        }
        return keys.stream()
            .filter(key -> reset.stream()
                .noneMatch(item -> key.equals(item) || key.startsWith(item + ".")))
            .toList();
    }

    /**
     * Filter merge/scroll/once metadata lists for a matching partial reload:
     * keep only keys reachable from {@code only}, drop keys excluded by
     * {@code except}; {@code except} wins over {@code only}. Full visits
     * (empty {@code only} + empty {@code except}) keep everything.
     *
     * @param keys   labeled prop paths
     * @param only   {@code X-Inertia-Partial-Data} paths
     * @param except {@code X-Inertia-Partial-Except} paths
     * @return surviving labels, in order
     */
    public static List<String> filterPartial(List<String> keys, Set<String> only, Set<String> except) {
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }
        var onlyKeys = only == null ? Set.<String>of() : only;
        var exclusions = except == null ? Set.<String>of() : except;
        if (onlyKeys.isEmpty() && exclusions.isEmpty()) {
            return keys;
        }
        var result = new java.util.ArrayList<String>();
        for (var key : keys) {
            if (key == null) continue;
            if (isExcludedPath(key, exclusions)) continue;
            if (!onlyKeys.isEmpty() && !isSelectedPath(key, onlyKeys)) continue;
            result.add(key);
        }
        return result;
    }

    /** `key` (or an ancestor of it) is excluded. */
    private static boolean isExcludedPath(String key, Set<String> patterns) {
        for (var pattern : patterns) {
            if (pattern == null) continue;
            if (pattern.equals(key)) return true;       // excluded itself
            if (key.startsWith(pattern + ".")) return true;   // excluded ancestor
            // A pattern inside `key` (`key.x`) removes only `key.x`, not `key`.
        }
        return false;
    }

    /** `key` can contribute given `patterns` (exact, ancestor, or inside). */
    private static boolean isSelectedPath(String key, Set<String> patterns) {
        for (var pattern : patterns) {
            if (pattern == null) continue;
            if (pattern.equals(key)) return true;
            if (pattern.startsWith(key + ".")) return true;   // `pattern` inside `key`
            if (key.startsWith(pattern + ".")) return true;   // `pattern` ancestor of `key`
        }
        return false;
    }
}
