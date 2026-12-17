package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class VersionPolicyTest {

    @Test
    void staleGetMismatch() {
        assertThat(VersionPolicy.isStale("GET", "old", "new", false)).isTrue();
    }

    @Test
    void matchingVersionsAreFresh() {
        assertThat(VersionPolicy.isStale("GET", "abc", "abc", false)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS"})
    void nonGetNeverStale(String method) {
        assertThat(VersionPolicy.isStale(method, "old", "new", false)).isFalse();
    }

    @Test
    void methodIsCaseInsensitive() {
        assertThat(VersionPolicy.isStale("get", "old", "new", false)).isTrue();
    }

    @Test
    void prefetchWithStaleVersionIsStale() {
        // H06: a stale prefetch also answers 409; the client decides what to
        // do with a background response.
        assertThat(VersionPolicy.isStale("GET", "old", "new", false)).isTrue();
    }

    @Test
    void missingVersionsAreUntrackedNeverStale() {
        assertThat(VersionPolicy.isStale("GET", null, "new", false)).isFalse();
        assertThat(VersionPolicy.isStale("GET", "", "new", false)).isFalse();
        assertThat(VersionPolicy.isStale("GET", "   ", "new", false)).isFalse();
        assertThat(VersionPolicy.isStale("GET", "old", null, false)).isFalse();
        assertThat(VersionPolicy.isStale("GET", null, null, false)).isFalse();
        assertThat(VersionPolicy.isStale(null, "old", "new", false)).isFalse();
    }

    @Test
    void versionEmptyStringCurrentlyTestedNotPromisedSemantic() {
        // Client version `""` on a versioned server is treated like absent:
        // not stale by default; `requireClientHeader=true` makes it stale.
        assertThat(VersionPolicy.isStale("GET", "", "test-version", false)).isFalse();
        assertThat(VersionPolicy.isStale("GET", "", "test-version", true)).isTrue();
        // Client `""` + server `""` + no strict policy => no mismatch.
        assertThat(VersionPolicy.isStale("GET", "", "", false)).isFalse();
    }

    @Test
    void strictPolicyTreatsMissingOrBlankClientHeaderAsStale() {
        assertThat(VersionPolicy.isStale("GET", null, "new", true)).isTrue();
        assertThat(VersionPolicy.isStale("GET", "", "new", true)).isTrue();
        assertThat(VersionPolicy.isStale("GET", "  ", "new", true)).isTrue();
        assertThat(VersionPolicy.isStale("GET", "new", "new", true)).isFalse();
        assertThat(VersionPolicy.isStale("GET", "old", "new", true)).isTrue();
        // No server version -> untracked even in strict mode.
        assertThat(VersionPolicy.isStale("GET", null, null, true)).isFalse();
        // Non-GET still never stale.
        assertThat(VersionPolicy.isStale("POST", null, "new", true)).isFalse();
    }

    @Test
    void mismatchCarriesLocationAndVersion() {
        var mismatch = VersionPolicy.mismatch("/events", "v2");
        assertThat(mismatch.location()).isEqualTo("/events");
        assertThat(mismatch.serverVersion()).isEqualTo("v2");
    }
}
