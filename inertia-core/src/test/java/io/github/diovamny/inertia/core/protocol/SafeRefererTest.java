package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;

import org.junit.jupiter.api.Test;

/** P1-4: Referer validation + empty-response fallback. */
class SafeRefererTest {

    private static final URI REQUEST = URI.create("https://example.com/app/dashboard?x=1#frag");

    // ---------- Referer acceptance ----------

    @Test
    void acceptsAbsoluteHttpHttpsSameOrigin() {
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com/app/users", REQUEST, false))
            .isEqualTo("https://example.com/app/users");
        assertThat(SafeReferer.safeSameOriginReferer("http://example.com/app/users", REQUEST, false)).isNull();   // scheme differs
        // scheme match: https request vs https referer
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com/app/users", REQUEST, false)).isNotNull();
    }

    @Test
    void schemeHostPortNormalization_originMatch() {
        assertThat(SafeReferer.safeSameOriginReferer("https://EXAMPLE.com/app/users", REQUEST, false)).isNotNull();
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com:443/app/users", REQUEST, false)).isNotNull();   // default port
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com:444/app/users", REQUEST, false)).isNull();   // different port
        assertThat(SafeReferer.safeSameOriginReferer("https://sub.example.com/app/users", REQUEST, false)).isNull();   // different host
        assertThat(SafeReferer.safeSameOriginReferer("http://example.com/app/users", REQUEST, false)).isNull();   // different scheme
    }

    @Test
    void rejectsCrossOriginProtocolRelativeMalformedNoHostBackslashControlsWhitespace() {
        var invalid = new String[] {
            null, "", "   ",
            " https://example.com/app",      // leading whitespace
            "https://example.com/app ",      // trailing whitespace
            "https://example.com/app\t",     // trailing control
            "https://exa mple.com/app",      // whitespace
            "//example.com/app",             // protocol-relative
            "/app/users",                    // not absolute
            "app/users",                     // relative
            "ftp://example.com/app",         // non-http
            "javascript:alert(1)",           // non-http
            "https:///app",                  // no host
            "https:///example.com/app",      // no host
            "https://user@example.com/app",  // ambiguous authority
            "https://user:pass@example.com/app",
            "https://example.com:80:90/app", // ambiguous port
            "https://example.com:/app",      // empty port
            "https://example.com\\app",      // backslash
            "https://example.com/app\\x",    // backslash
            "https://example.com/app\nx",    // control
            "https://example.com/appx",      // well-formed but would match check; keep
            "https://example.com/%zz",       // malformed percent
        };
        // `https://example.com/appx` is well-formed same-origin; remove from invalid
        var list = new java.util.ArrayList<java.util.List<String>>();
        for (var s : invalid) list.add(java.util.Collections.singletonList(s));
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com/appx", REQUEST, false)).isNotNull();   // sanity
        for (var s : invalid) {
            if ("https://example.com/appx".equals(s)) continue;
            assertThat(SafeReferer.safeSameOriginReferer(s, REQUEST, false)).as("invalid referer: %s", s).isNull();
        }
    }

    @Test
    void rejectsCrossOriginEvenWhenSamePath() {
        assertThat(SafeReferer.safeSameOriginReferer("https://evil.com/app/dashboard", REQUEST, false)).isNull();
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com.evil.com/app", REQUEST, false)).isNull();
    }

    // ---------- GET same-URL check ----------

    @Test
    void getRejectsSameUrlNormalizedIgnoringFragment() {
        // current = https://example.com/app/dashboard?x=1#frag
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com/app/dashboard?x=1", REQUEST, true)).isNull();   // fragment irrelevant
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com/app/dashboard?x=1#other", REQUEST, true)).isNull();
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com/app/dashboard?x=1#frag", REQUEST, true)).isNull();
        assertThat(SafeReferer.safeSameOriginReferer("https://EXAMPLE.com:443/app/dashboard?x=1", REQUEST, true)).isNull();   // scheme+host+port+path+query
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com/app/dashboard?x=2", REQUEST, true)).isNotNull();   // query differs
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com/app/dashboard", REQUEST, true)).isNotNull();   // query differs
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com/app/other?x=1", REQUEST, true)).isNotNull();
        // dot-segment normalization
        assertThat(SafeReferer.safeSameOriginReferer("https://example.com/app/x/../dashboard?x=1", REQUEST, true)).isNull();
    }

    @Test
    void getInvalidOrMissingRefererNoRedirect() {
        assertThat(SafeReferer.emptyResponseRedirectTarget("GET", null, REQUEST, "")).isNull();
        assertThat(SafeReferer.emptyResponseRedirectTarget("GET", "", REQUEST, "")).isNull();
        assertThat(SafeReferer.emptyResponseRedirectTarget("GET", "malformed", REQUEST, "")).isNull();
        assertThat(SafeReferer.emptyResponseRedirectTarget("GET", "https://evil.com/", REQUEST, "")).isNull();
        // valid referer naming another page on same origin
        assertThat(SafeReferer.emptyResponseRedirectTarget("GET", "https://example.com/app/users", REQUEST, ""))
            .isEqualTo("https://example.com/app/users");
    }

    // ---------- unsafe fallback ----------

    @Test
    void unsafeMissingInvalidRefererFallsBackToContextRoot() {
        assertThat(SafeReferer.emptyResponseRedirectTarget("POST", null, REQUEST, "")).isEqualTo("/");
        assertThat(SafeReferer.emptyResponseRedirectTarget("PUT", "malformed", REQUEST, "")).isEqualTo("/");
        assertThat(SafeReferer.emptyResponseRedirectTarget("DELETE", "https://evil.com/", REQUEST, "")).isEqualTo("/");
        assertThat(SafeReferer.emptyResponseRedirectTarget("PATCH", null, REQUEST, null)).isEqualTo("/");   // root app
    }

    @Test
    void unsafeFallbackUsesFrameworkContextPathNotBlindRoot() {
        assertThat(SafeReferer.emptyResponseRedirectTarget("POST", null, REQUEST, "/app")).isEqualTo("/app/");
        assertThat(SafeReferer.emptyResponseRedirectTarget("POST", "", REQUEST, "/app")).isEqualTo("/app/");
        assertThat(SafeReferer.emptyResponseRedirectTarget("POST", null, REQUEST, "")).isEqualTo("/");
        assertThat(SafeReferer.emptyResponseRedirectTarget("POST", null, REQUEST, null)).isEqualTo("/");
    }

    @Test
    void unsafeValidSameOriginRefererWins() {
        assertThat(SafeReferer.emptyResponseRedirectTarget("POST", "https://example.com/app/users", REQUEST, "/app"))
            .isEqualTo("https://example.com/app/users");
    }

    @Test
    void noSafeInternalFallbackReturnsNull() {
        assertThat(SafeReferer.contextRoot("app")).isNull();        // not framework context path form
        assertThat(SafeReferer.contextRoot("app/")).isNull();
        assertThat(SafeReferer.contextRoot("//evil.com")).isNull();
        assertThat(SafeReferer.contextRoot("http://x")).isNull();
        assertThat(SafeReferer.contextRoot("/app\\x")).isNull();
        assertThat(SafeReferer.contextRoot("/app /x")).isNull();
        assertThat(SafeReferer.contextRoot("/app/../x")).isNull();
        assertThat(SafeReferer.contextRoot("/app/./x")).isNull();
    }
}
