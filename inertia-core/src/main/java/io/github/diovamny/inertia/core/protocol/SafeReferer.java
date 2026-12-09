package io.github.diovamny.inertia.core.protocol;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Objects;

/**
 * Validation and resolution of the {@code Referer} header used for
 * empty-response redirects (P1-4).
 *
 * <p>Only absolute, well-formed, same-origin HTTP(S) referers are accepted;
 * nothing else can steer the client. Unsafe requests needing a fallback go to
 * {@code contextPath + "/"} obtained from the framework, never a blind
 * {@code "/"}. On a {@code GET}, a referer naming the same URL as the request
 * (scheme / host / port / path / query; fragment does not change the resource)
 * is rejected.</p>
 */
public final class SafeReferer {

    private SafeReferer() {
    }

    /**
     * Compute the empty-response redirect target, or {@code null} when no safe
     * redirect can be emitted.
     *
     * @param method      HTTP method
     * @param referer     raw {@code Referer} header, may be {@code null}
     * @param requestUri  absolute current request URI, may be {@code null}
     * @param contextPath framework context path ({@code ""} / {@code null} root),
     *                    used for unsafe-method fallback; never assumed {@code "/"}
     * @return a safe redirect location, or {@code null}
     */
    public static String emptyResponseRedirectTarget(
            String method, String referer, URI requestUri, String contextPath) {
        boolean isGet = method != null && method.equalsIgnoreCase("GET");
        boolean unsafe = !isGet;   // empty-response conversion only applies to non-GET
        // ^ caller restricts; we don't require unsafe here; resolve referer first.

        var safeReferer = safeSameOriginReferer(referer, requestUri, isGet);
        if (safeReferer != null) {
            return safeReferer;
        }
        // GETs aren't converted for empty 200s by callers; but if called,
        // a GET with invalid/missing referer never falls back.
        if (isGet) {
            return null;
        }
        if (unsafe) {
            return contextRoot(contextPath);
        }
        return null;
    }

    /**
     * Validate a {@code Referer} header value; returns it unchanged when it is
     * a safe, same-origin absolute HTTP(S) target, else {@code null}.
     */
    public static String safeSameOriginReferer(String referer, URI requestUri, boolean rejectSameOnGet) {
        var target = parseSafeAbsoluteHttpUri(referer);
        if (target == null) {
            return null;
        }
        var origin = requestUri;
        if (origin == null || !isHttp(origin.getScheme())) {
            return null;
        }
        if (origin.getHost() == null) {
            return null;
        }
        if (!sameOrigin(target, origin)) {
            return null;
        }
        if (rejectSameOnGet && sameUrlIgnoringFragment(target, origin)) {
            return null;
        }
        return referer;   // unchanged; leading/trailing whitespace already rejected
    }

    /** Safe in-app fallback {@code contextPath + "/"}; {@code null} when not computable. */
    public static String contextRoot(String contextPath) {
        String base = contextPath == null ? "" : contextPath;
        if (base.isEmpty()) return "/";
        if (!base.startsWith("/")) return null;
        if (base.startsWith("//")) return null;
        if (hasUnsafeCharacters(base)) return null;
        for (int i = 0; i < base.length(); i++) {
            if (Character.isWhitespace(base.charAt(i))) return null;
        }
        if (base.contains("://")) return null;
        for (var segment : base.split("/")) {
            if (segment.equals(".") || segment.equals("..")) return null;
        }
        String target = base + "/";   // requirement form: `contextPath + "/"`
        try {
            var parsed = new URI(target);
            if (parsed.isAbsolute() || parsed.getRawAuthority() != null) return null;
        } catch (URISyntaxException e) {
            return null;
        }
        return target;
    }

    // ---------- URI parsing / normalization ----------

    /** Parse `value` as an absolute, well-formed, unambiguous HTTP(S) URI. */
    private static URI parseSafeAbsoluteHttpUri(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        if (value.charAt(0) == ' ' || value.charAt(value.length() - 1) == ' '
                || !value.trim().equals(value)) {
            return null;   // leading/trailing whitespace
        }
        if (value.trim().isEmpty()) {
            return null;
        }
        if (hasUnsafeCharacters(value)) {
            return null;   // backslash / control
        }
        // Reject any whitespace anywhere (URI would reject most, but be strict).
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) {
                return null;
            }
        }
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException e) {
            return null;   // malformed
        }
        if (!uri.isAbsolute() || !isHttp(uri.getScheme())) {
            return null;   // protocol-relative / non-http(s)
        }
        if (value.startsWith("//")) {
            return null;
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            return null;   // no host
        }
        if (uri.getRawUserInfo() != null) {
            return null;   // ambiguous authority
        }
        var rawAuthority = uri.getRawAuthority();
        if (rawAuthority == null || rawAuthority.isBlank()) {
            return null;
        }
        if (rawAuthority.contains("@") || rawAuthority.contains("\\")) {
            return null;
        }
        if (rawAuthority.endsWith(":")) {
            return null;   // empty port
        }
        // `http://host:80:90` / stray colon in authority for non-IPv6 hosts.
        if (!uri.getHost().contains(":") /* IPv4/name */ ) {
            // rawAuthority = [userinfo@]host[:port]; userinfo already rejected.
            var afterHost = rawAuthority;
            int at = afterHost.lastIndexOf('@');
            if (at >= 0) return null;
            // Strip trailing `:digits` port if present.
            int colon = afterHost.lastIndexOf(':');
            if (colon >= 0) {
                var portPart = afterHost.substring(colon + 1);
                if (portPart.isEmpty() || !portPart.chars().allMatch(Character::isDigit)) {
                    return null;
                }
            }
        }
        return uri;
    }

    private static boolean hasUnsafeCharacters(String value) {
        if (value == null) return true;
        if (value.contains("\\")) return true;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isISOControl(c)) return true;
        }
        return false;
    }

    private static boolean isHttp(String scheme) {
        return scheme != null
            && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"));
    }

    private static boolean sameOrigin(URI a, URI b) {
        return equalsIgnoreCase(a.getScheme(), b.getScheme())
            && equalsIgnoreCase(a.getHost(), b.getHost())
            && effectivePort(a) == effectivePort(b);
    }

    private static boolean sameUrlIgnoringFragment(URI a, URI b) {
        var na = normalizeForComparison(a);
        var nb = normalizeForComparison(b);
        return equalsIgnoreCase(na.getScheme(), nb.getScheme())
            && equalsIgnoreCase(na.getHost(), nb.getHost())
            && effectivePort(na) == effectivePort(nb)
            && equals(normalizedPath(na), normalizedPath(nb))
            && equals(na.getRawQuery(), nb.getRawQuery());
    }

    private static URI stripFragment(URI uri) {
        try {
            return new URI(uri.getScheme(), uri.getRawAuthority(), uri.getRawPath(),
                uri.getRawQuery(), null);
        } catch (URISyntaxException e) {
            return uri;
        }
    }

    /** Drop fragment + normalize dot segments for comparison. */
    private static URI normalizeForComparison(URI uri) {
        return stripFragment(uri).normalize();
    }

    private static String normalizedPath(URI uri) {
        var p = uri.getRawPath();
        return p == null || p.isEmpty() ? "" : p;
    }

    private static int effectivePort(URI uri) {
        int port = uri.getPort();
        if (port != -1) return port;
        var scheme = uri.getScheme();
        if (scheme == null) return -1;
        return switch (scheme.toLowerCase(java.util.Locale.ROOT)) {
            case "http" -> 80;
            case "https" -> 443;
            default -> -1;
        };
    }

    private static boolean equalsIgnoreCase(String a, String b) {
        return Objects.equals(
            a == null ? null : a.toLowerCase(java.util.Locale.ROOT),
            b == null ? null : b.toLowerCase(java.util.Locale.ROOT));
    }

    private static boolean equals(Object a, Object b) {
        return Objects.equals(a, b);
    }
}
