package io.github.diovamny.inertia.core.protocol;

/**
 * Absolute public URL of the version conflict (protocol: asset versioning).
 *
 * <p>{@code page.url} is deliberately request-relative and may stay relative:
 * the page object reports it as-is so deep links and the browser address bar
 * keep the shape the application produced. The {@code 409} a stale client
 * receives is a navigation directive, though, and the client must be able to
 * visit it directly, so {@code X-Inertia-Location} carries the public origin
 * (configured or resolved by the framework), the deployment prefix and the
 * original path and query. The raw query string is preserved verbatim so
 * percent-encoded characters and repeated parameters survive unchanged.</p>
 */
public final class PublicUrl {

    private PublicUrl() {
    }

    /**
     * Compose the absolute public URL of a conflict.
     *
     * @param configuredOrigin an explicit public origin, or {@code null} to
     *                         resolve it from the request
     * @param scheme           the request scheme (or the forwarded one)
     * @param authority        the request authority {@code host[:port]}, or {@code null}
     * @param requestUrl       the request-relative URL (path, with query)
     * @return the absolute URL; falls back to the origin plus {@code "/"} when
     *         there is no request URL
     */
    public static String conflict(String configuredOrigin, String scheme, String authority,
            String requestUrl) {
        // An already-absolute target (a redirect to another origin, a
        // configured URL) is preserved verbatim.
        if (requestUrl != null && isAbsolute(requestUrl)) {
            return requestUrl;
        }
        return resolveOrigin(configuredOrigin, scheme, authority) + suffix(requestUrl);
    }

    /**
     * Resolve the public origin: an explicit configured origin wins over the
     * one the framework resolved from the request (which already reflects a
     * trusted-proxy configuration). A trailing slash is removed so the
     * appended path never doubles it.
     *
     * @param configuredOrigin an explicit public origin, or {@code null}
     * @param scheme           the request scheme
     * @param authority        the request authority {@code host[:port]}, or {@code null}
     * @return the origin without a trailing slash
     */
    public static String resolveOrigin(String configuredOrigin, String scheme, String authority) {
        if (configuredOrigin != null && !configuredOrigin.isBlank()) {
            var origin = configuredOrigin.trim();
            while (origin.endsWith("/")) {
                origin = origin.substring(0, origin.length() - 1);
            }
            return origin;
        }
        var resolvedScheme = (scheme == null || scheme.isBlank()) ? "http" : scheme;
        if (authority == null || authority.isBlank()) {
            return resolvedScheme + "://";
        }
        return resolvedScheme + "://" + authority;
    }

    private static String suffix(String requestUrl) {
        if (requestUrl == null || requestUrl.isEmpty()) {
            return "/";
        }
        if (requestUrl.startsWith("//")) {
            // Protocol-relative: the origin of the request is the prefix.
            return requestUrl;
        }
        if (isAbsolute(requestUrl)) {
            return requestUrl;
        }
        if (requestUrl.startsWith("/")) {
            return requestUrl;
        }
        return "/" + requestUrl;
    }

    private static boolean isAbsolute(String url) {
        int i = url.indexOf("://");
        if (i <= 0) {
            return false;
        }
        for (char c : url.substring(0, i).toCharArray()) {
            boolean schemeChar = Character.isLetterOrDigit(c) || c == '+' || c == '-' || c == '.';
            if (!schemeChar) {
                return false;
            }
        }
        return true;
    }
}
