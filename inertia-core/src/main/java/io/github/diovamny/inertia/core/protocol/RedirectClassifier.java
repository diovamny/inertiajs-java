package io.github.diovamny.inertia.core.protocol;

/**
 * Redirect classification for Inertia visits (protocol: redirects).
 *
 * <p>Normative order for an Inertia request:</p>
 *
 * <ol>
 *   <li>A validated external HTTP(S) destination on {@code 301}/{@code 302}/
 *       {@code 303} becomes {@code 409 + X-Inertia-Location}, regardless of the
 *       request method. {@code 307}/{@code 308} stay intact.</li>
 *   <li>An internal redirect that {@link HttpMethodSemantics#requiresSeeOther(
 *       String) requires See Other} is normalized from {@code 301}/{@code 302}
 *       to {@code 303}.</li>
 *   <li>A same-origin fragment target on {@code 301}/{@code 302}/{@code 303}
 *       (non-prefetch) becomes {@code 409 + X-Inertia-Redirect}.</li>
 * </ol>
 *
 * <p>{@link UrlIdentity.Kind#INVALID_OR_UNSAFE} targets are always rejected
 * with {@code 400} and never reflected in a header. Plain requests preserve
 * their status except for the {@code 301}/{@code 302 → 303} normalization.</p>
 */
public final class RedirectClassifier {

    private RedirectClassifier() {
    }

    /** Wire shape of a classified redirect. */
    public enum Kind {
        /** Emit {@code Location} with the decision status. */
        LOCATION,
        /** Emit {@code X-Inertia-Location} with status {@code 409}. */
        CONFLICT_LOCATION,
        /** Emit {@code X-Inertia-Redirect} with status {@code 409}. */
        CONFLICT_REDIRECT,
        /** Reject with status {@code 400}; never emit a location header. */
        REJECTED
    }

    /**
     * A classified redirect.
     *
     * @param status HTTP status code
     * @param kind wire shape
     * @param location validated normalized target, or {@code null} when rejected
     */
    public record Decision(int status, Kind kind, String location) {
    }

    /**
     * Classify a redirect.
     *
     * @param method the original request method, case-insensitive
     * @param responseStatus the redirect status produced by the application
     * @param inertia whether this is an Inertia visit
     * @param prefetch whether this is a prefetch visit
     * @param fullPage whether a full-page visit was forced
     * @param target the result of {@link UrlIdentity#classify(String, String, String)}
     * @return the decision (status, shape and validated target)
     */
    public static Decision classify(String method, int responseStatus, boolean inertia,
            boolean prefetch, boolean fullPage, UrlIdentity.Classification target) {
        if (target == null || target.kind() == UrlIdentity.Kind.INVALID_OR_UNSAFE) {
            return new Decision(400, Kind.REJECTED, null);
        }
        var location = target.normalized();
        var status = responseStatus;

        if (inertia && fullPage) {
            return new Decision(409, Kind.CONFLICT_LOCATION, location);
        }

        if (inertia && isRedirect(status) && target.kind() == UrlIdentity.Kind.EXTERNAL_HTTP_S) {
            // 301/302/303 regardless of the request method; 307/308 untouched.
            if (status == 301 || status == 302 || status == 303) {
                return new Decision(409, Kind.CONFLICT_LOCATION, location);
            }
            return new Decision(status, Kind.LOCATION, location);
        }

        if (!inertia) {
            if ((status == 301 || status == 302) && redirectRequiresSeeOther(method)) {
                return new Decision(303, Kind.LOCATION, location);
            }
            return new Decision(status, Kind.LOCATION, location);
        }

        // Internal (or no target): See Other normalization first, then fragment.
        if ((status == 301 || status == 302) && redirectRequiresSeeOther(method)) {
            status = 303;
        }

        if ((status == 301 || status == 302 || status == 303) && !prefetch
                && target.kind() == UrlIdentity.Kind.INTERNAL
                && location != null && location.indexOf('#') >= 0) {
            return new Decision(409, Kind.CONFLICT_REDIRECT, location);
        }

        return new Decision(status, Kind.LOCATION, location);
    }

    /**
     * Convenience overload that classifies the target first.
     *
     * @param method the original request method, case-insensitive
     * @param responseStatus the redirect status produced by the application
     * @param inertia whether this is an Inertia visit
     * @param prefetch whether this is a prefetch visit
     * @param fullPage whether a full-page visit was forced
     * @param location the redirect target
     * @param requestScheme the current request scheme, if known
     * @param requestAuthority the current request authority, if known
     * @return the decision
     */
    public static Decision classify(String method, int responseStatus, boolean inertia,
            boolean prefetch, boolean fullPage, String location,
            String requestScheme, String requestAuthority) {
        return classify(method, responseStatus, inertia, prefetch, fullPage,
            UrlIdentity.classify(location, requestScheme, requestAuthority));
    }

    /**
     * Whether a method's redirect must be {@code 303 See Other} (Inertia
     * 3.11: PUT, PATCH, DELETE and QUERY). Shared so both adapters classify
     * {@code QUERY} identically without duplicating method lists.
     *
     * @param method the HTTP method, case-insensitive
     * @return {@code true} when a redirect must become {@code 303}
     */
    public static boolean requiresSeeOther(String method) {
        return HttpMethodSemantics.requiresSeeOther(method);
    }

    /**
     * Resolve the back-navigation target, preferring the referer.
     *
     * @param referer the {@code Referer} header, if any
     * @param fallback used when the referer is missing or blank
     * @return the referer, or the fallback
     */
    public static String refererOr(String referer, String fallback) {
        return referer != null && !referer.isBlank() ? referer : fallback;
    }

    /**
     * Redirect normalization policy. {@link HttpMethodSemantics#
     * requiresSeeOther(String)} covers {@code PUT}/{@code PATCH}/{@code DELETE}/
     * {@code QUERY}; {@code POST} keeps its historical {@code 303} behaviour as a
     * separate, explicit policy (it is never added to
     * {@code requiresSeeOther}). {@code HEAD} keeps {@code 302}.
     */
    private static boolean redirectRequiresSeeOther(String method) {
        return HttpMethodSemantics.requiresSeeOther(method)
            || "POST".equalsIgnoreCase(method);
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }
}
