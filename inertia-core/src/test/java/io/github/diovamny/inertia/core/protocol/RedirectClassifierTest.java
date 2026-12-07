package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RedirectClassifierTest {

    private static final UrlIdentity.Classification INTERNAL =
        UrlIdentity.classify("/dash", "https", "app.test");
    private static final UrlIdentity.Classification EXTERNAL =
        UrlIdentity.classify("https://other.test/x", "https", "app.test");
    private static final UrlIdentity.Classification INVALID =
        UrlIdentity.classify("//evil.test", "https", "app.test");

    @Test
    void getRedirectIsFound() {
        var decision = RedirectClassifier.classify("GET", 302, true, false, false, INTERNAL);
        assertThat(decision.status()).isEqualTo(302);
        assertThat(decision.kind()).isEqualTo(RedirectClassifier.Kind.LOCATION);
        assertThat(decision.location()).isEqualTo("/dash");
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE", "QUERY"})
    void mutationRedirectIsSeeOther(String method) {
        var decision = RedirectClassifier.classify(method, 302, true, false, false, INTERNAL);
        assertThat(decision.status()).isEqualTo(303);
        assertThat(decision.kind()).isEqualTo(RedirectClassifier.Kind.LOCATION);
    }

    @Test
    void headKeepsFound() {
        var decision = RedirectClassifier.classify("HEAD", 302, true, false, false, INTERNAL);
        assertThat(decision.status()).isEqualTo(302);
    }

    @Test
    void fragmentTargetBecomesConflictRedirect() {
        var target = UrlIdentity.classify("/page#section", "https", "app.test");
        var decision = RedirectClassifier.classify("GET", 302, true, false, false, target);
        assertThat(decision.status()).isEqualTo(409);
        assertThat(decision.kind()).isEqualTo(RedirectClassifier.Kind.CONFLICT_REDIRECT);
        assertThat(decision.location()).isEqualTo("/page#section");
    }

    @Test
    void prefetchFragmentStaysStandardRedirect() {
        var target = UrlIdentity.classify("/page#section", "https", "app.test");
        var decision = RedirectClassifier.classify("GET", 302, true, true, false, target);
        assertThat(decision.status()).isEqualTo(302);
    }

    @Test
    void forcedFullPageOnInertiaIsConflictLocation() {
        var decision = RedirectClassifier.classify("GET", 302, true, false, true, INTERNAL);
        assertThat(decision.status()).isEqualTo(409);
        assertThat(decision.kind()).isEqualTo(RedirectClassifier.Kind.CONFLICT_LOCATION);
    }

    @Test
    void forcedFullPageWinsOverFragment() {
        var target = UrlIdentity.classify("/page#section", "https", "app.test");
        var decision = RedirectClassifier.classify("GET", 302, true, false, true, target);
        assertThat(decision.kind()).isEqualTo(RedirectClassifier.Kind.CONFLICT_LOCATION);
    }

    @Test
    void nonInertiaFragmentStaysStandardRedirect() {
        var target = UrlIdentity.classify("/page#section", "https", "app.test");
        var decision = RedirectClassifier.classify("GET", 302, false, false, false, target);
        assertThat(decision.status()).isEqualTo(302);
        assertThat(decision.kind()).isEqualTo(RedirectClassifier.Kind.LOCATION);
    }

    @Test
    void externalRedirectIsConflictLocationRegardlessOfMethod() {
        for (var method : new String[] {"GET", "POST", "PUT", "PATCH", "DELETE", "QUERY"}) {
            var decision = RedirectClassifier.classify(method, 302, true, false, false, EXTERNAL);
            assertThat(decision.status()).as(method).isEqualTo(409);
            assertThat(decision.kind()).as(method).isEqualTo(RedirectClassifier.Kind.CONFLICT_LOCATION);
        }
    }

    @Test
    void externalRedirectFor301And303IsConflictLocation() {
        assertThat(RedirectClassifier.classify("PUT", 301, true, false, false, EXTERNAL).status()).isEqualTo(409);
        assertThat(RedirectClassifier.classify("PUT", 303, true, false, false, EXTERNAL).status()).isEqualTo(409);
    }

    @Test
    void externalRedirectKeeps307And308() {
        assertThat(RedirectClassifier.classify("PUT", 307, true, false, false, EXTERNAL).status()).isEqualTo(307);
        assertThat(RedirectClassifier.classify("PUT", 308, true, false, false, EXTERNAL).status()).isEqualTo(308);
    }

    @Test
    void internalRedirectKeeps307And308() {
        assertThat(RedirectClassifier.classify("PUT", 307, true, false, false, INTERNAL).status()).isEqualTo(307);
        assertThat(RedirectClassifier.classify("PUT", 308, true, false, false, INTERNAL).status()).isEqualTo(308);
    }

    @Test
    void invalidTargetIsRejectedWithoutLocation() {
        var decision = RedirectClassifier.classify("GET", 302, true, false, false, INVALID);
        assertThat(decision.status()).isEqualTo(400);
        assertThat(decision.kind()).isEqualTo(RedirectClassifier.Kind.REJECTED);
        assertThat(decision.location()).isNull();
    }

    @Test
    void plainRequestNormalizesOnly301And302() {
        assertThat(RedirectClassifier.classify("PUT", 302, false, false, false, INTERNAL).status()).isEqualTo(303);
        assertThat(RedirectClassifier.classify("PUT", 301, false, false, false, INTERNAL).status()).isEqualTo(303);
        assertThat(RedirectClassifier.classify("PUT", 303, false, false, false, INTERNAL).status()).isEqualTo(303);
        assertThat(RedirectClassifier.classify("GET", 301, false, false, false, INTERNAL).status()).isEqualTo(301);
    }

    @Test
    void refererOrPrefersReferer() {
        assertThat(RedirectClassifier.refererOr("http://app/back", "/")).isEqualTo("http://app/back");
        assertThat(RedirectClassifier.refererOr(null, "/")).isEqualTo("/");
        assertThat(RedirectClassifier.refererOr("  ", "/fallback")).isEqualTo("/fallback");
    }
}
