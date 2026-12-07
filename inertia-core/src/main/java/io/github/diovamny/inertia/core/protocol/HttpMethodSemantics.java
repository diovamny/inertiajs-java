package io.github.diovamny.inertia.core.protocol;

/**
 * HTTP method semantics for the Inertia protocol.
 *
 * <p>These are four <em>separate</em> questions and must never be conflated:</p>
 *
 * <ul>
 *   <li>{@link #isSafe(String)}: the method is safe/idempotent by HTTP
 *       semantics (RFC 9110 and RFC 10008 for {@code QUERY}).</li>
 *   <li>{@link #isStateChanging(String)} / {@link #isUnsafe(String)}: the
 *       method can change server state (CSRF scope). {@code QUERY} is
 *       explicitly excluded.</li>
 *   <li>{@link #requiresSeeOther(String)}: an Inertia redirect after this
 *       method must become {@code 303 See Other}. {@code POST} is not included
 *       automatically.</li>
 *   <li>{@link #supportsInertiaValidation(String)}: the method can carry a
 *       payload that the adapter may answer with Inertia validation errors.
 *       This does not make the method unsafe.</li>
 * </ul>
 */
public final class HttpMethodSemantics {

    private HttpMethodSemantics() {
    }

    /**
     * Whether a method is safe/idempotent ({@code GET}, {@code HEAD},
     * {@code OPTIONS}, {@code TRACE}, {@code QUERY}).
     *
     * @param method the HTTP method, case-insensitive, may be {@code null}
     * @return {@code true} for safe methods
     */
    public static boolean isSafe(String method) {
        return "GET".equalsIgnoreCase(method)
            || "HEAD".equalsIgnoreCase(method)
            || "OPTIONS".equalsIgnoreCase(method)
            || "TRACE".equalsIgnoreCase(method)
            || "QUERY".equalsIgnoreCase(method);
    }

    /**
     * Whether a method can change server state (CSRF scope):
     * {@code POST}, {@code PUT}, {@code PATCH} and {@code DELETE}.
     *
     * <p>{@code QUERY} is deliberately excluded: it is safe and idempotent per
     * RFC 10008 even though it may carry a request body.</p>
     *
     * @param method the HTTP method, case-insensitive, may be {@code null}
     * @return {@code true} for state-changing methods
     */
    public static boolean isStateChanging(String method) {
        return "POST".equalsIgnoreCase(method)
            || "PUT".equalsIgnoreCase(method)
            || "PATCH".equalsIgnoreCase(method)
            || "DELETE".equalsIgnoreCase(method);
    }

    /**
     * Alias of {@link #isStateChanging(String)} for call sites that reason in
     * terms of safe vs unsafe methods.
     *
     * @param method the HTTP method, case-insensitive, may be {@code null}
     * @return {@code true} for unsafe methods
     */
    public static boolean isUnsafe(String method) {
        return isStateChanging(method);
    }

    /**
     * Whether an Inertia redirect after this method must use
     * {@code 303 See Other}: {@code PUT}, {@code PATCH}, {@code DELETE} and
     * {@code QUERY}. {@code POST} is intentionally not included here; its
     * behaviour is governed by the adapters' existing redirect policy.
     *
     * @param method the HTTP method, case-insensitive, may be {@code null}
     * @return {@code true} when {@code 301}/{@code 302} must become {@code 303}
     */
    public static boolean requiresSeeOther(String method) {
        return "PUT".equalsIgnoreCase(method)
            || "PATCH".equalsIgnoreCase(method)
            || "DELETE".equalsIgnoreCase(method)
            || "QUERY".equalsIgnoreCase(method);
    }

    /**
     * Whether the method can carry a payload that participates in Inertia
     * validation ({@code POST}, {@code PUT}, {@code PATCH}, {@code DELETE},
     * {@code QUERY}).
     *
     * @param method the HTTP method, case-insensitive, may be {@code null}
     * @return {@code true} when validation errors may be returned
     */
    public static boolean supportsInertiaValidation(String method) {
        return "POST".equalsIgnoreCase(method)
            || "PUT".equalsIgnoreCase(method)
            || "PATCH".equalsIgnoreCase(method)
            || "DELETE".equalsIgnoreCase(method)
            || "QUERY".equalsIgnoreCase(method);
    }
}
