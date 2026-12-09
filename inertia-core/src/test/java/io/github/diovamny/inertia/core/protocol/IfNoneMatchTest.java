package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** P1-4: RFC If-None-Match parsing + weak matching. */
class IfNoneMatchTest {

    private static final String ETAG = "\"abc123\"";

    @Test
    void wildcardSingleValid() {
        assertThat(IfNoneMatch.matchesIfNoneMatch("*", ETAG)).isTrue();
        assertThat(IfNoneMatch.matchesIfNoneMatch(" * ", ETAG)).isTrue();
    }

    @Test
    void wildcardRejectedWhenNotSingle() {
        assertThat(IfNoneMatch.matchesIfNoneMatch("*, \"x\"", ETAG)).isFalse();
        assertThat(IfNoneMatch.matchesIfNoneMatch("* ,\"x\"", ETAG)).isFalse();
        assertThat(IfNoneMatch.matchesIfNoneMatch("*x", ETAG)).isFalse();
        assertThat(IfNoneMatch.matchesIfNoneMatch("**", ETAG)).isFalse();
    }

    @Test
    void listMatching() {
        assertThat(IfNoneMatch.matchesIfNoneMatch("\"other\", \"abc123\"", ETAG)).isTrue();
        assertThat(IfNoneMatch.matchesIfNoneMatch("\"other\",\"abc123\" ,\"x\"", ETAG)).isTrue();
        assertThat(IfNoneMatch.matchesIfNoneMatch("\"other\"", ETAG)).isFalse();
    }

    @Test
    void weakAndStrongMatch_weakComparisonIgnoresWPrefix() {
        assertThat(IfNoneMatch.matchesIfNoneMatch(ETAG, ETAG)).isTrue();          // strong
        assertThat(IfNoneMatch.matchesIfNoneMatch("W/" + ETAG, ETAG)).isTrue();   // weak match
        assertThat(IfNoneMatch.matchesIfNoneMatch(ETAG, "W/" + ETAG)).isTrue();   // current weak
        assertThat(IfNoneMatch.matchesIfNoneMatch("W/\"other\"", ETAG)).isFalse();
    }

    @Test
    void commasInsideQuotedOpaqueTagNotSplit() {
        var etag = "\"a,b\"";
        assertThat(IfNoneMatch.matchesIfNoneMatch("\"a,b\"", etag)).isTrue();
        assertThat(IfNoneMatch.matchesIfNoneMatch("\"x\", \"a,b\", \"y\"", etag)).isTrue();
        assertThat(IfNoneMatch.matchesIfNoneMatch("\"x\",\"a,b\"", etag)).isTrue();
        assertThat(IfNoneMatch.matchesIfNoneMatch("\"a\"", etag)).isFalse();   // `a` != `a,b`
        assertThat(IfNoneMatch.matchesIfNoneMatch("\"a,b\"x", etag)).isFalse();   // malformed
        assertThat(IfNoneMatch.matchesIfNoneMatch("W/\"a,b\"", etag)).isTrue();
    }

    @Test
    void malformedNoMatchNoThrow() {
        String[] malformed = {
            null, "", "   ", "W/" + ETAG + "x", "W/ \"" + "abc123\"" /*W/ space*/,
            "W/" + ETAG + " extra", ETAG + "x", ETAG + " " + ETAG /*two tags no comma*/,
            "\"unterminated", "unterminated\"", "\"x\" ,", ", \"x\"", "W/\"x", "W/",
            "W/x", "x", "\"x\" y", "*x", "* , \"x\"" , "\"x\" \"y\"" , "\"a,b" , "a,b"
        };
        // `W/ "a"` case
        assertThat(IfNoneMatch.matchesIfNoneMatch("W/ \"" + "abc123\"" , ETAG)).isFalse();
        for (var m : malformed) {
            assertThat(IfNoneMatch.matchesIfNoneMatch(m, ETAG)).as("malformed: %s", m).isFalse();
        }
    }

    @Test
    void invalidCurrentEtagNoMatch() {
        assertThat(IfNoneMatch.matchesIfNoneMatch(ETAG, null)).isFalse();
        assertThat(IfNoneMatch.matchesIfNoneMatch(ETAG, "")).isFalse();
        assertThat(IfNoneMatch.matchesIfNoneMatch(ETAG, "abc")).isFalse();   // unquoted current
        assertThat(IfNoneMatch.matchesIfNoneMatch(ETAG, "\"abc\"")).isFalse();   // opaque mismatch
        assertThat(IfNoneMatch.matchesIfNoneMatch(ETAG, "\"abc123\"")).isTrue();
    }

    @Test
    void caseSensitiveOpaqueTag() {
        assertThat(IfNoneMatch.matchesIfNoneMatch("\"ABC123\"", ETAG)).isFalse();
    }
}
