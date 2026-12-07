package io.github.diovamny.inertia.core.protocol;

/**
 * HTTP methods that Inertia v3.11 treats as state-changing.
 *
 * @deprecated Use {@link HttpMethodSemantics} instead. This facade remains only
 *     for binary compatibility and delegates to the authoritative semantics;
 *     in particular {@link #isStateChanging(String)} no longer includes
 *     {@code QUERY}.
 */
@Deprecated
public final class StateChangingMethods {

    private StateChangingMethods() {
    }

    /**
     * Whether a method must use {@code 303 See Other} after a redirect.
     *
     * @param method the HTTP method, case-insensitive
     * @return {@code true} for {@code PUT}, {@code PATCH}, {@code DELETE} and
     *     {@code QUERY}
     * @see HttpMethodSemantics#requiresSeeOther(String)
     */
    public static boolean requiresSeeOther(String method) {
        return HttpMethodSemantics.requiresSeeOther(method);
    }

    /**
     * Whether a method can change server state (CSRF scope).
     *
     * @param method the HTTP method, case-insensitive
     * @return {@code true} for {@code POST}, {@code PUT}, {@code PATCH} and
     *     {@code DELETE}
     * @see HttpMethodSemantics#isStateChanging(String)
     */
    public static boolean isStateChanging(String method) {
        return HttpMethodSemantics.isStateChanging(method);
    }

    /**
     * Whether a method is safe/idempotent.
     *
     * @param method the HTTP method, case-insensitive
     * @return {@code true} for {@code GET}, {@code HEAD}, {@code OPTIONS},
     *     {@code TRACE} and {@code QUERY}
     * @see HttpMethodSemantics#isSafe(String)
     */
    public static boolean isSafe(String method) {
        return HttpMethodSemantics.isSafe(method);
    }
}
