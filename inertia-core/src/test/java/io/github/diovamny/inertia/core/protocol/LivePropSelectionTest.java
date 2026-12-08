package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;

class LivePropSelectionTest {

    private static final String COMPONENT = "Users/Index";

    @Test
    void noPartialComponentOrMismatchSelectsEverything() {
        assertThat(LivePropSelection.isSelected(
            "users", COMPONENT, null, Set.of("profile"), Set.of())).isTrue();
        assertThat(LivePropSelection.isSelected(
            "users", COMPONENT, "Other/Page", Set.of("profile"), Set.of())).isTrue();
    }

    @Test
    void matchingComponentWithoutFiltersSelectsEverything() {
        assertThat(LivePropSelection.isSelected(
            "users", COMPONENT, COMPONENT, Set.of(), Set.of())).isTrue();
    }

    @Test
    void exceptExcludesTheKeyAndItsDescendants() {
        assertThat(LivePropSelection.isSelected(
            "users", COMPONENT, COMPONENT, Set.of(), Set.of("users"))).isFalse();
        assertThat(LivePropSelection.isSelected(
            "users.name", COMPONENT, COMPONENT, Set.of(), Set.of("users"))).isFalse();
        assertThat(LivePropSelection.isSelected(
            "orders", COMPONENT, COMPONENT, Set.of(), Set.of("users"))).isTrue();
    }

    @Test
    void onlyMatchesKeyDescendantOrAncestor() {
        assertThat(LivePropSelection.isSelected(
            "profile", COMPONENT, COMPONENT, Set.of("profile"), Set.of())).isTrue();
        assertThat(LivePropSelection.isSelected(
            "profile", COMPONENT, COMPONENT, Set.of("profile.name"), Set.of())).isTrue();
        assertThat(LivePropSelection.isSelected(
            "profile.name", COMPONENT, COMPONENT, Set.of("profile"), Set.of())).isTrue();
        assertThat(LivePropSelection.isSelected(
            "orders", COMPONENT, COMPONENT, Set.of("profile"), Set.of())).isFalse();
    }

    @Test
    void selectionCancelledByExceptOnItself() {
        assertThat(LivePropSelection.isSelected(
            "profile", COMPONENT, COMPONENT,
            Set.of("profile.name"), Set.of("profile.name"))).isFalse();
    }

    @Test
    void selectionCancelledByExceptOnAnAncestor() {
        assertThat(LivePropSelection.isSelected(
            "profile", COMPONENT, COMPONENT,
            Set.of("profile.name"), Set.of("profile"))).isFalse();
    }

    @Test
    void ancestorSelectionSurvivesChildExcept() {
        // Root is still selected; the builder prunes the excepted child later.
        assertThat(LivePropSelection.isSelected(
            "profile", COMPONENT, COMPONENT,
            Set.of("profile"), Set.of("profile.name"))).isTrue();
    }

    @Test
    void nullKeyIsNeverSelected() {
        assertThat(LivePropSelection.isSelected(
            null, COMPONENT, COMPONENT, Set.of(), Set.of())).isFalse();
    }
}
