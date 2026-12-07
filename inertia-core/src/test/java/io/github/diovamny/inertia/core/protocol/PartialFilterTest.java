package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.model.AlwaysProp;

class PartialFilterTest {

    @Test
    void matchesComponentRequiresEquality() {
        assertThat(PartialFilter.matchesComponent("Users/Index", "Users/Index")).isTrue();
        assertThat(PartialFilter.matchesComponent("Users/Index", "Users/Show")).isFalse();
        assertThat(PartialFilter.matchesComponent(null, "Users/Index")).isFalse();
        assertThat(PartialFilter.matchesComponent("Users/Index", null)).isFalse();
    }

    @Test
    void parseCsvTrimsDedupsAndDropsBlanks() {
        assertThat(PartialFilter.parseCsv("a, b,,a , ,c")).containsExactly("a", "b", "c");
        assertThat(PartialFilter.parseCsv(null)).isEmpty();
        assertThat(PartialFilter.parseCsv("  ")).isEmpty();
        assertThat(PartialFilter.parseCsvList("x,y")).isEqualTo(List.of("x", "y"));
    }

    @Test
    void emptyFiltersPassEverythingPlusAlways() {
        var props = Map.<String, Object>of("a", 1, "b", 2);
        var filtered = PartialFilter.filter(props, Map.of("errors", Map.of()), Set.of(), Set.of());
        assertThat(filtered).containsKeys("a", "b", "errors");
    }

    @Test
    void onlyNarrowsAndExceptRemoves() {
        var props = new LinkedHashMap<String, Object>();
        props.put("a", 1);
        props.put("b", 2);
        props.put("c", 3);
        var filtered = PartialFilter.filter(props, Map.of(), Set.of("a", "b"), Set.of("b"));
        assertThat(filtered).containsOnlyKeys("a");
    }

    @Test
    void dotNotationSelectsNestedPaths() {
        var props = new LinkedHashMap<String, Object>();
        props.put("users", new LinkedHashMap<>(Map.of("data", List.of(1), "meta", Map.of("page", 2))));
        props.put("other", 9);
        var filtered = PartialFilter.filter(props, Map.of(), Set.of("users.data"), Set.of());
        assertThat(filtered).containsOnlyKeys("users");
        assertThat(filtered.get("users")).isEqualTo(Map.of("data", List.of(1)));
    }

    @Test
    void dotNotationExceptPrunesNestedPaths() {
        var props = new LinkedHashMap<String, Object>();
        props.put("users", new LinkedHashMap<>(Map.of("data", List.of(1), "meta", Map.of("page", 2))));
        var filtered = PartialFilter.filter(props, Map.of(), Set.of(), Set.of("users.meta"));
        assertThat(filtered.get("users")).isEqualTo(Map.of("data", List.of(1)));
    }

    @Test
    void alwaysSurvivesExcept() {
        var props = Map.<String, Object>of("a", 1);
        var filtered = PartialFilter.filter(props, Map.of("errors", Map.of()), Set.of(), Set.of("errors", "a"));
        assertThat(filtered).containsKey("errors");
        assertThat(filtered).doesNotContainKey("a");
    }

    @Test
    void selectedNullIsKept() {
        var props = new LinkedHashMap<String, Object>();
        props.put("a", null);
        var filtered = PartialFilter.filter(props, Map.of(), Set.of("a"), Set.of());
        assertThat(filtered).containsKey("a");
        assertThat(filtered.get("a")).isNull();
    }

    @Test
    void matchingPrefixesAndSelection() {
        assertThat(PartialFilter.matchingPrefixes("users", Set.of("users.data", "other")))
            .containsExactly("data");
        assertThat(PartialFilter.isSelected("users", Set.of("users.data"))).isTrue();
        assertThat(PartialFilter.isSelected("users", Set.of("other"))).isFalse();
        assertThat(PartialFilter.isExcluded("users", Set.of("users"))).isTrue();
        assertThat(PartialFilter.isExcluded("users", Set.of("users.data"))).isFalse();
    }

    // --- A-01: Lists and arrays (Rails 3.24.0 semantics) -------------------

    private static Map<String, Object> row(String name, String email) {
        var row = new LinkedHashMap<String, Object>();
        row.put("name", name);
        row.put("email", email);
        return row;
    }

    @Test
    void numericSegmentAppliesOnlyToItsIndexAndMasksOtherMaps() {
        var rows = List.of(row("a", "a@"), row("b", "b@"));
        var filtered = PartialFilter.filter(Map.of("rows", rows), Map.of(), Set.of("rows.0.name"), Set.of());
        assertThat(filtered.get("rows")).isEqualTo(List.of(Map.of("name", "a"), Map.of()));
    }

    @Test
    void nonNumericSegmentDoesNotInventWildcards() {
        var rows = List.of(row("a", "a@"), row("b", "b@"));
        var filtered = PartialFilter.filter(Map.of("rows", rows), Map.of(), Set.of("rows.name"), Set.of());
        assertThat(filtered.get("rows")).isEqualTo(List.of(Map.of("name", "a"), Map.of("name", "b")));
    }

    @Test
    void outOfRangeIndexKeepsListLengthWithEmptyMaps() {
        var rows = List.of(row("a", "a@"), row("b", "b@"));
        var filtered = PartialFilter.filter(Map.of("rows", rows), Map.of(), Set.of("rows.9.name"), Set.of());
        assertThat(filtered.get("rows")).isEqualTo(List.of(Map.of(), Map.of()));
    }

    @Test
    void exceptRemovesNestedKeyInsideIndexedMap() {
        var rows = List.of(row("a", "a@"), row("b", "b@"));
        var filtered = PartialFilter.filter(Map.of("rows", rows), Map.of(), Set.of(), Set.of("rows.0.email"));
        assertThat(filtered.get("rows")).isEqualTo(List.of(
            Map.of("name", "a"), Map.of("name", "b", "email", "b@")));
    }

    @Test
    void exceptWholeIndexReplacesMapWithEmptyMap() {
        var rows = List.of(row("a", "a@"), row("b", "b@"));
        var filtered = PartialFilter.filter(Map.of("rows", rows), Map.of(), Set.of(), Set.of("rows.0"));
        assertThat(filtered.get("rows")).isEqualTo(List.of(Map.of(), Map.of("name", "b", "email", "b@")));
    }

    @Test
    void unselectedScalarsInListBecomeNull() {
        var filtered = PartialFilter.filter(Map.of("rows", List.of("a", "b")), Map.of(),
            Set.of("rows.0"), Set.of());
        assertThat(filtered.get("rows")).isEqualTo(java.util.Arrays.asList("a", null));
    }

    @Test
    void nonNumericSelectionOnScalarListYieldsNulls() {
        var filtered = PartialFilter.filter(Map.of("rows", List.of("a", "b")), Map.of(),
            Set.of("rows.name"), Set.of());
        assertThat(filtered.get("rows")).isEqualTo(java.util.Arrays.asList(null, null));
    }

    @Test
    void exceptScalarInListBecomesNull() {
        var filtered = PartialFilter.filter(Map.of("rows", List.of("a", "b")), Map.of(),
            Set.of(), Set.of("rows.1"));
        assertThat(filtered.get("rows")).isEqualTo(java.util.Arrays.asList("a", null));
    }

    @Test
    void nestedMapThatBecomesEmptyIsSkipped() {
        var props = new LinkedHashMap<String, Object>();
        var user = new LinkedHashMap<String, Object>();
        user.put("a", Map.of("x", 1));
        user.put("b", 2);
        props.put("user", user);
        var filtered = PartialFilter.filter(props, Map.of(), Set.of("user.a.y"), Set.of());
        assertThat(filtered).doesNotContainKey("user");
    }

    @Test
    void originallyEmptyMapStaysAnEmptyObject() {
        var props = new LinkedHashMap<String, Object>();
        props.put("user", new LinkedHashMap<String, Object>());
        var filtered = PartialFilter.filter(props, Map.of(), Set.of("user"), Set.of());
        assertThat(filtered).containsKey("user");
        assertThat(filtered.get("user")).isEqualTo(Map.of());
    }

    @Test
    void primitiveIntArrayMaterializesNullsWithoutLosingLength() {
        var filtered = PartialFilter.filter(Map.of("rows", new int[] {1, 2, 3}), Map.of(),
            Set.of("rows.0"), Set.of());
        assertThat(filtered.get("rows")).isInstanceOf(Object[].class);
        assertThat((Object[]) filtered.get("rows")).containsExactly(1, null, null);
    }

    @Test
    void primitiveLongArrayExceptWholeElementKeepsOrder() {
        var filtered = PartialFilter.filter(Map.of("rows", new long[] {10L, 20L, 30L}), Map.of(),
            Set.of(), Set.of("rows.1"));
        assertThat((Object[]) filtered.get("rows")).containsExactly(10L, null, 30L);
    }

    @Test
    void alwaysPropSurvivesInsideUnselectedIndex() {
        var rows = List.of(Map.of("errors", AlwaysProp.of("keep")), Map.of("name", "b"));
        var filtered = PartialFilter.filter(Map.of("rows", rows), Map.of(),
            Set.of("rows.1.name"), Set.of());
        assertThat(filtered.get("rows")).isEqualTo(List.of(Map.of("errors", "keep"), Map.of("name", "b")));
    }

    @Test
    void suppliersAreNeverInvokedToDeterminePlaceholders() {
        var calls = new AtomicInteger();
        Supplier<String> supplier = () -> {
            calls.incrementAndGet();
            return "value";
        };
        var rows = List.of(supplier, supplier);
        var filtered = PartialFilter.filter(Map.of("rows", rows), Map.of(),
            Set.of("rows.0.name"), Set.of());
        assertThat(calls).hasValue(0);
        assertThat(filtered.get("rows")).isEqualTo(java.util.Arrays.asList(null, null));
    }

    @Test
    void numericMapKeysAreNotTreatedAsListIndices() {
        var props = new LinkedHashMap<String, Object>();
        props.put("0", row("a", "a@"));
        var filtered = PartialFilter.filter(props, Map.of(), Set.of("0.name"), Set.of());
        assertThat(filtered.get("0")).isEqualTo(Map.of("name", "a"));
    }
}
