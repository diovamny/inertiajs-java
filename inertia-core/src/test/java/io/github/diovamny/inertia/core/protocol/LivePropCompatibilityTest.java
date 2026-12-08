package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;

import io.github.diovamny.inertia.core.model.InertiaConfigurationException;

import org.junit.jupiter.api.Test;

class LivePropCompatibilityTest {

    @Test
    void liveAndMergeConflict() {
        assertThatThrownBy(() -> LivePropCompatibility.assertCompatible(
            "users", List.of("users"), Set.of()))
            .isInstanceOf(InertiaConfigurationException.class)
            .hasMessageContaining("merge");
    }

    @Test
    void liveAndNestedPathConflict() {
        assertThatThrownBy(() -> LivePropCompatibility.assertCompatible(
            "users", List.of("users.pagination"), Set.of()))
            .isInstanceOf(InertiaConfigurationException.class);
        assertThatThrownBy(() -> LivePropCompatibility.assertCompatible(
            "users.data", List.of("users"), Set.of()))
            .isInstanceOf(InertiaConfigurationException.class);
    }

    @Test
    void liveAndScrollConflict() {
        assertThatThrownBy(() -> LivePropCompatibility.assertCompatible(
            "feed", List.of(), Set.of("feed")))
            .isInstanceOf(InertiaConfigurationException.class)
            .hasMessageContaining("scroll");
    }

    @Test
    void disjointPathsAreCompatible() {
        assertThatCode(() -> LivePropCompatibility.assertCompatible(
            "profile", List.of("users"), Set.of("feed")))
            .doesNotThrowAnyException();
        assertThatCode(() -> LivePropCompatibility.assertCompatible(
            "profile", null, null))
            .doesNotThrowAnyException();
    }

    @Test
    void nullLiveKeyIsIgnored() {
        assertThatCode(() -> LivePropCompatibility.assertCompatible(
            null, List.of("users"), Set.of("feed")))
            .doesNotThrowAnyException();
    }

    @Test
    void assertAllCompatibleChecksEveryKey() {
        assertThatThrownBy(() -> LivePropCompatibility.assertAllCompatible(
            List.of("profile", "feed"), List.of("users"), Set.of("feed")))
            .isInstanceOf(InertiaConfigurationException.class);
        assertThatCode(() -> LivePropCompatibility.assertAllCompatible(
            List.of("profile"), List.of("users"), Set.of("feed")))
            .doesNotThrowAnyException();
    }

    @Test
    void relatedDetectsAncestorsAndDescendants() {
        assertThat(LivePropCompatibility.related("a", "a")).isTrue();
        assertThat(LivePropCompatibility.related("a.b", "a")).isTrue();
        assertThat(LivePropCompatibility.related("a", "a.b")).isTrue();
        assertThat(LivePropCompatibility.related("ab", "a")).isFalse();
        assertThat(LivePropCompatibility.related(null, "a")).isFalse();
    }
}
