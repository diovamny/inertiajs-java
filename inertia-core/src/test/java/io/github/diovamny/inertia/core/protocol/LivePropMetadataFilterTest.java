package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.model.LiveChannel;
import io.github.diovamny.inertia.core.model.LivePropListener;
import io.github.diovamny.inertia.core.model.LivePropMetadata;

/** P1-3: single `liveProps` pruning policy. */
class LivePropMetadataFilterTest {

    private static LivePropMetadata meta(String channelName) {
        return new LivePropMetadata(
            List.of(new LivePropListener(new LiveChannel(channelName, "public", null), "Updated")),
            null);
    }

    private static Map<String, LivePropMetadata> registry() {
        var m = new LinkedHashMap<String, LivePropMetadata>();
        m.put("order", meta("orders.1"));
        m.put("stats", meta("stats"));
        m.put("mirror", meta("mirror"));
        return m;
    }

    private static Map<String, LivePropMetadata> filter(
            boolean matchingPartial, Set<String> only, Set<String> except,
            Set<String> parentWasResolved, Set<String> alwaysKeys) {
        return LivePropMetadataFilter.filter(
            registry(), "Dashboard", matchingPartial, only, except, parentWasResolved, alwaysKeys);
    }

    @Test
    void fullVisitEmitsAllIncludingDeferredAndOmittedValues() {
        var out = filter(false, Set.of(), Set.of(), Set.of(), Set.of());
        assertThat(out.keySet()).containsExactly("order", "stats", "mirror");
    }

    @Test
    void componentMismatchFull_emitsAll() {
        // matchingPartial=false already encodes component match
        var out = filter(false, Set.of("x"), Set.of(), Set.of(), Set.of());
        assertThat(out.keySet()).containsExactly("order", "stats", "mirror");
    }

    @Test
    void matchingPartialOnlySelected() {
        var out = filter(true, Set.of("order"), Set.of(), Set.of(), Set.of());
        assertThat(out.keySet()).containsExactly("order");
    }

    @Test
    void matchingPartialOnlyExcludes() {
        var out = filter(true, Set.of("other"), Set.of(), Set.of(), Set.of());
        assertThat(out.keySet()).isEmpty();
    }

    @Test
    void matchingPartialOnlyChildSelectsParent() {
        var out = filter(true, Set.of("order.revision"), Set.of(), Set.of(), Set.of());
        assertThat(out.keySet()).containsExactly("order");
    }

    @Test
    void matchingPartialOnlyParentChildPathSelectsKeyWhenKeyInside() {
        var out = filter(true, Set.of("order.revision"), Set.of(), Set.of(), Set.of());
        assertThat(out.keySet()).containsExactly("order");
    }

    @Test
    void matchingPartialNoFilters_emitsAllReachable() {
        var out = filter(true, Set.of(), Set.of(), Set.of(), Set.of());
        assertThat(out.keySet()).containsExactly("order", "stats", "mirror");
    }

    @Test
    void matchingPartialExceptExcludesKeyAndDescendants() {
        var out = filter(true, Set.of("order"), Set.of("order.revision"), Set.of(), Set.of());
        // `only=order` + `except=order.revision` keeps `order` per LivePropSelection
        // unless `except=order`. Full exclusion uses `except=order`:
        assertThat(out.keySet()).contains("order");   // `order.revision` cancels nested only `order.revision`, not root `order`
        var out2 = filter(true, Set.of("order"), Set.of("order"), Set.of(), Set.of());
        assertThat(out2.keySet()).isEmpty();
    }

    @Test
    void matchingPartialExceptWinsOverOnly() {
        var out = filter(true, Set.of("order"), Set.of("order"), Set.of(), Set.of());
        assertThat(out.keySet()).isEmpty();
    }

    @Test
    void matchingPartialExceptOnlyExcludedUnselected() {
        var out = filter(true, Set.of("order"), Set.of("stats"), Set.of(), Set.of());
        assertThat(out.keySet()).containsExactly("order");
    }

    @Test
    void parentWasResolvedIncludesKey() {
        var out = filter(true, Set.of("other"), Set.of(), Set.of("order"), Set.of());
        assertThat(out.keySet()).containsExactly("order");
    }

    @Test
    void alwaysPropIncludesKey() {
        var out = filter(true, Set.of("other"), Set.of(), Set.of(), Set.of("order"));
        assertThat(out.keySet()).containsExactly("order");
    }

    @Test
    void neverPruneByValuePresence_norEmitEmptyJustBecauseOmitted() {
        // Filter operates on registration metadata, not page.props; value
        // absence doesn't drop selected keys.
        var out = filter(true, Set.of("order"), Set.of(), Set.of(), Set.of());
        assertThat(out).containsKey("order");
    }

    // ---------- MergeLabels.filterPartial ----------

    @Test
    void mergeMetadataFilteredByMatchingPaths_exceptWins() {
        var keys = List.of("items", "tags", "config", "items.id", "items.name", "scroll");
        assertThat(MergeLabels.filterPartial(keys, Set.of("items", "tags"), Set.of()))
            .contains("items", "tags", "items.id", "items.name");   // descendants under selected `items`
            // `scroll` unselected
        assertThat(MergeLabels.filterPartial(keys, Set.of("items"), Set.of("items.name")))
            .contains("items", "items.id")   // `except=items.name` removes only `items.name`
            .doesNotContain("items.name");
        assertThat(MergeLabels.filterPartial(keys, Set.of("items"), Set.of("items")))
            .doesNotContain("items", "items.id", "items.name");   // `except` cancels `only`
        assertThat(MergeLabels.filterPartial(keys, Set.of("items.name"), Set.of()))
            .contains("items.name");   // full nested path selection
    }

    @Test
    void mergeFilter_fullMatchingPartialWithNoFilters_keepsAll() {
        var keys = List.of("a", "b.c", "scroll");
        assertThat(MergeLabels.filterPartial(keys, Set.of(), Set.of())).containsExactlyElementsOf(keys);
    }
}
