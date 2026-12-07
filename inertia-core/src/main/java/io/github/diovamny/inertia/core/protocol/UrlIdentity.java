package io.github.diovamny.inertia.core.protocol;

import java.net.IDN;
import java.net.URI;
import java.util.Locale;

/**
 * Fail-closed classification of redirect targets (protocol: redirects).
 *
 * <p>Every adapter delegates here; there are no local classifiers. The target
 * is classified into one of three outcomes instead of an ambiguous boolean:</p>
 *
 * <ul>
 *   <li>{@link Kind#INTERNAL}: a validated same-origin path or absolute
 *       HTTP(S) URL.</li>
 *   <li>{@link Kind#EXTERNAL_HTTP_S}: a validated absolute {@code http}/
 *       {@code https} URL for another origin. Only this outcome may follow the
 *       Inertia {@code 409 + X-Inertia-Location} flow.</li>
 *   <li>{@link Kind#INVALID_OR_UNSAFE}: anything ambiguous, malformed,
 *       scheme-relative ({@code //host}, {@code /\host}, {@code \\host}) or
 *       using a non-HTTP(S) scheme. The value must never be reflected in a
 *       {@code Location} or {@code X-Inertia-Location} header.</li>
 * </ul>
 *
 * <p>Leading/trailing whitespace, control characters, backslashes and invalid
 * URI sequences are rejected before parsing. Absolute URLs are only same-origin
 * when scheme, normalized host (case-insensitive, IDN to ASCII) and effective
 * port (with {@code 80}/{@code 443} defaults) match the request origin.
 * Userinfo never changes host identity. Unparseable targets fail closed: they
 * are invalid, never silently treated as an internal path.</p>
 */
public final class UrlIdentity {

    private UrlIdentity() {
    }

    /** Classification of a redirect target. */
    public enum Kind {
        /** Validated same-origin target. */
        INTERNAL,
        /** Validated absolute HTTP(S) target for another origin. */
        EXTERNAL_HTTP_S,
        /** Ambiguous, malformed or non-HTTP(S) target; must be rejected. */
        INVALID_OR_UNSAFE
    }

    /**
     * A classified target.
     *
     * @param kind the classification
     * @param normalized the validated, normalized target to emit in a header
     *     ({@code null} when there is no target or the target is rejected)
     */
    public record Classification(Kind kind, String normalized) {

        /** Whether the target is a validated external HTTP(S) URL. */
        public boolean isExternal() {
            return kind == Kind.EXTERNAL_HTTP_S;
        }

        /** Whether the target must be rejected without emitting a header. */
        public boolean isRejected() {
            return kind == Kind.INVALID_OR_UNSAFE;
        }
    }

    /**
     * Classify a redirect target against the request origin.
     *
     * @param location the redirect target, relative or absolute
     * @param requestScheme the current request scheme (e.g. {@code https}), if known
     * @param requestAuthority the current request authority ({@code host} or
     *     {@code host:port}), if known
     * @return the classification; never {@code null}
     */
    public static Classification classify(String location, String requestScheme, String requestAuthority) {
        if (location == null) {
            return new Classification(Kind.INTERNAL, null);
        }
        if (location.isEmpty()) {
            return new Classification(Kind.INTERNAL, "");
        }
        if (!location.equals(location.strip())) {
            return reject();
        }
        for (int i = 0; i < location.length(); i++) {
            char c = location.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return reject();
            }
        }
        if (location.indexOf('\\') >= 0) {
            return reject();
        }
        // Scheme-relative or protocol-relative forms are never internal.
        if (location.startsWith("//")) {
            return reject();
        }
        final URI uri;
        try {
            uri = new URI(location);
        } catch (Exception e) {
            return reject();
        }

        if (!uri.isAbsolute()) {
            // A relative reference must not carry an authority; that would be
            // a scheme-relative URL, already rejected above.
            if (uri.getRawAuthority() != null) {
                return reject();
            }
            return new Classification(Kind.INTERNAL, location);
        }

        var scheme = uri.getScheme();
        if (scheme == null) {
            return reject();
        }
        var lowerScheme = scheme.toLowerCase(Locale.ROOT);
        if (!lowerScheme.equals("http") && !lowerScheme.equals("https")) {
            return reject();
        }
        var host = uri.getHost();
        if (host == null || host.isBlank()) {
            return reject();
        }
        var normalizedHost = normalizeHost(host);
        if (normalizedHost == null || normalizedHost.isBlank()) {
            return reject();
        }
        var normalizedUri = normalizeAbsolute(uri, lowerScheme, normalizedHost);

        if (requestScheme == null || requestAuthority == null) {
            // Cannot prove same-origin: fail closed to a full navigation.
            return new Classification(Kind.EXTERNAL_HTTP_S, normalizedUri);
        }
        var wanted = splitAuthority(requestAuthority);
        if (wanted == null) {
            return new Classification(Kind.EXTERNAL_HTTP_S, normalizedUri);
        }
        var wantedHost = normalizeHost(wanted.host());
        if (wantedHost == null || !wantedHost.equalsIgnoreCase(normalizedHost)) {
            return new Classification(Kind.EXTERNAL_HTTP_S, normalizedUri);
        }
        if (!lowerScheme.equalsIgnoreCase(requestScheme)) {
            return new Classification(Kind.EXTERNAL_HTTP_S, normalizedUri);
        }
        if (effectivePort(lowerScheme, uri.getPort()) != effectivePort(requestScheme, wanted.port())) {
            return new Classification(Kind.EXTERNAL_HTTP_S, normalizedUri);
        }
        return new Classification(Kind.INTERNAL, normalizedUri);
    }

    /**
     * Whether a redirect target points outside the application.
     *
     * <p>Invalid/unsafe targets report {@code false} here so legacy callers do
     * not misroute them; new callers must use {@link #classify(String, String,
     * String)} and reject them explicitly.</p>
     *
     * @param location the redirect target, relative or absolute
     * @param requestScheme the current request scheme (e.g. {@code https}), if known
     * @param requestAuthority the current request authority ({@code host} or
     *     {@code host:port}), if known
     * @return {@code true} only for validated external HTTP(S) targets
     */
    public static boolean isExternal(String location, String requestScheme, String requestAuthority) {
        return classify(location, requestScheme, requestAuthority).isExternal();
    }

    private static Classification reject() {
        return new Classification(Kind.INVALID_OR_UNSAFE, null);
    }

    private static String normalizeAbsolute(URI uri, String scheme, String host) {
        var builder = new StringBuilder();
        builder.append(scheme).append("://").append(host);
        int port = uri.getPort();
        if (port >= 0 && port != defaultPort(scheme)) {
            builder.append(':').append(port);
        }
        var rawPath = uri.getRawPath();
        if (rawPath != null) {
            builder.append(rawPath);
        }
        if (uri.getRawQuery() != null) {
            builder.append('?').append(uri.getRawQuery());
        }
        if (uri.getRawFragment() != null) {
            builder.append('#').append(uri.getRawFragment());
        }
        return builder.toString();
    }

    private static String normalizeHost(String host) {
        if (host == null || host.isBlank()) {
            return null;
        }
        var value = host.trim();
        if (value.startsWith("[")) {
            return value.toLowerCase(Locale.ROOT);
        }
        try {
            return IDN.toASCII(value, IDN.ALLOW_UNASSIGNED).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Split an authority into host and port.
     *
     * @param authority {@code host}, {@code host:port}, {@code [::1]} or {@code [::1]:port}
     * @return the parts (port {@code -1} when absent), or {@code null} when unparseable
     */
    static HostPort splitAuthority(String authority) {
        if (authority == null || authority.isBlank()) {
            return null;
        }
        var value = authority.trim();
        if (value.startsWith("[")) {
            var close = value.indexOf(']');
            if (close < 0) {
                return null;
            }
            var host = value.substring(0, close + 1);
            var rest = value.substring(close + 1);
            if (rest.isEmpty()) {
                return new HostPort(host, -1);
            }
            if (!rest.startsWith(":")) {
                return null;
            }
            var port = parsePort(rest.substring(1));
            return port == null ? null : new HostPort(host, port);
        }
        var colon = value.lastIndexOf(':');
        if (colon < 0) {
            return new HostPort(value, -1);
        }
        var port = parsePort(value.substring(colon + 1));
        if (port == null) {
            return null;
        }
        return new HostPort(value.substring(0, colon), port);
    }

    private static Integer parsePort(String raw) {
        try {
            var port = Integer.parseInt(raw);
            return port >= 0 && port <= 65535 ? port : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int defaultPort(String scheme) {
        if ("http".equalsIgnoreCase(scheme)) {
            return 80;
        }
        if ("https".equalsIgnoreCase(scheme)) {
            return 443;
        }
        return -1;
    }

    private static int effectivePort(String scheme, int port) {
        if (port >= 0) {
            return port;
        }
        if ("http".equalsIgnoreCase(scheme)) {
            return 80;
        }
        if ("https".equalsIgnoreCase(scheme)) {
            return 443;
        }
        return -1;
    }

    /**
     * A parsed authority.
     *
     * @param host host or bracketed IPv6 literal
     * @param port explicit port, or {@code -1} when absent
     */
    record HostPort(String host, int port) {
    }
}
