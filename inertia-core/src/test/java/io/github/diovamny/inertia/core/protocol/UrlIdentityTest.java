package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UrlIdentityTest {

    private static UrlIdentity.Kind kind(String location, String scheme, String authority) {
        return UrlIdentity.classify(location, scheme, authority).kind();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/dash", "/", "/a/b?x=1"})
    void relativePathsAreInternal(String location) {
        assertThat(kind(location, "https", "app.test")).isEqualTo(UrlIdentity.Kind.INTERNAL);
    }

    @Test
    void nullAndEmptyAreInternal() {
        assertThat(kind(null, "https", "app.test")).isEqualTo(UrlIdentity.Kind.INTERNAL);
        assertThat(kind("", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INTERNAL);
    }

    @Test
    void sameOriginIsInternal() {
        assertThat(kind("https://app.test/dash", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INTERNAL);
        assertThat(kind("https://app.test:8443/dash", "https", "app.test:8443"))
            .isEqualTo(UrlIdentity.Kind.INTERNAL);
    }

    @Test
    void schemeAndHostCompareCaseInsensitively() {
        assertThat(kind("HTTPS://APP.TEST/dash", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INTERNAL);
        assertThat(kind("https://APP.test/dash", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INTERNAL);
    }

    @Test
    void defaultPortsNormalize() {
        assertThat(kind("http://app.test:80/x", "http", "app.test")).isEqualTo(UrlIdentity.Kind.INTERNAL);
        assertThat(kind("http://app.test/x", "http", "app.test:80")).isEqualTo(UrlIdentity.Kind.INTERNAL);
        assertThat(kind("https://app.test:443/x", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INTERNAL);
    }

    @Test
    void differentHostSchemeOrPortIsExternal() {
        assertThat(kind("https://other.test/", "https", "app.test")).isEqualTo(UrlIdentity.Kind.EXTERNAL_HTTP_S);
        assertThat(kind("http://app.test/", "https", "app.test")).isEqualTo(UrlIdentity.Kind.EXTERNAL_HTTP_S);
        assertThat(kind("https://app.test:8443/", "https", "app.test")).isEqualTo(UrlIdentity.Kind.EXTERNAL_HTTP_S);
        assertThat(kind("https://app.test/", "https", "app.test:8443")).isEqualTo(UrlIdentity.Kind.EXTERNAL_HTTP_S);
    }

    @Test
    void unparseableAndNonHttpTargetsAreRejected() {
        assertThat(kind("https://", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
        assertThat(kind("mailto:user@app.test", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
        assertThat(kind("javascript:alert(1)", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
        assertThat(kind("data:text/html,x", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
        assertThat(kind("ftp://app.test/x", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
    }

    @Test
    void absoluteTargetWithoutKnownOriginIsExternal() {
        assertThat(kind("https://app.test/", null, null)).isEqualTo(UrlIdentity.Kind.EXTERNAL_HTTP_S);
    }

    @Test
    void absoluteOriginWithoutPathIsNotRewritten() {
        assertThat(UrlIdentity.classify("https://example.com", "https", "app.test").normalized())
            .isEqualTo("https://example.com");
        assertThat(UrlIdentity.classify("https://example.com?q=1#top", "https", "app.test").normalized())
            .isEqualTo("https://example.com?q=1#top");
    }

    @Test
    void schemeRelativeAndBackslashFormsAreRejected() {
        for (var rejected : new String[] {
            "//evil.test", "///evil.test", "////evil.test",
            "\\\\evil.test", "\\evil.test", "/\\evil.test", "/\\/evil.test",
        }) {
            assertThat(kind(rejected, "https", "app.test"))
                .as(rejected)
                .isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
        }
    }

    @Test
    void leadingOrTrailingWhitespaceAndControlsAreRejected() {
        assertThat(kind(" /dash", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
        assertThat(kind("/dash ", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
        assertThat(kind("/dash\n", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
        assertThat(kind("/da\u0000sh", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
    }

    @Test
    void malformedUriIsRejected() {
        assertThat(kind("http://[::1", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
        assertThat(kind("https://app.test/%zz", "https", "app.test")).isEqualTo(UrlIdentity.Kind.INVALID_OR_UNSAFE);
    }

    @Test
    void userinfoNeverMakesAnExternalHostInternal() {
        var result = UrlIdentity.classify("https://trusted.test@evil.test/x", "https", "app.test");
        assertThat(result.kind()).isEqualTo(UrlIdentity.Kind.EXTERNAL_HTTP_S);
        assertThat(result.normalized()).doesNotContain("trusted.test@");
    }

    @Test
    void idnHostsNormalizeToAscii() {
        assertThat(kind("https://xn--bcher-kva.test/x", "https", "bücher.test"))
            .isEqualTo(UrlIdentity.Kind.INTERNAL);
    }

    @Test
    void ipv6AuthoritiesCompare() {
        assertThat(kind("http://[::1]/x", "http", "[::1]")).isEqualTo(UrlIdentity.Kind.INTERNAL);
        assertThat(kind("http://[::1]:8080/x", "http", "[::1]:8080")).isEqualTo(UrlIdentity.Kind.INTERNAL);
        assertThat(kind("http://[::1]:9090/x", "http", "[::1]:8080")).isEqualTo(UrlIdentity.Kind.EXTERNAL_HTTP_S);
    }

    @Test
    void isExternalOnlyReportsValidatedExternalTargets() {
        assertThat(UrlIdentity.isExternal("https://other.test/x", "https", "app.test")).isTrue();
        assertThat(UrlIdentity.isExternal("/dash", "https", "app.test")).isFalse();
        assertThat(UrlIdentity.isExternal("//evil.test/x", "https", "app.test")).isFalse();
        assertThat(UrlIdentity.isExternal("javascript:alert(1)", "https", "app.test")).isFalse();
    }
}
