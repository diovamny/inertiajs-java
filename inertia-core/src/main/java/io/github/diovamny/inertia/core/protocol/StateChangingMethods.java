package io.github.diovamny.inertia.core.protocol;

/** HTTP methods that Inertia v3.11 treats as state-changing. */
public final class StateChangingMethods {

    private StateChangingMethods() {
    }

    /**
     * Whether a method must use {@code 303 See Other} after a redirect.
     * Includes {@code QUERY} (RFC 9110 / Inertia 3.11).
     */
    public static boolean requiresSeeOther(String method) {
        return "PUT".equalsIgnoreCase(method)
            || "PATCH".equalsIgnoreCase(method)
            || "DELETE".equalsIgnoreCase(method)
            || "QUERY".equalsIgnoreCase(method);
    }

    /**
     * Whether a method can change server state (CSRF scope). Includes POST.
     */
    public static boolean isStateChanging(String method) {
        return "POST".equalsIgnoreCase(method) || requiresSeeOther(method);
    }

    /** Whether a method is safe/idempotent for redirect and CSRF decisions. */
    public static boolean isSafe(String method) {
        return "GET".equalsIgnoreCase(method)
            || "HEAD".equalsIgnoreCase(method)
            || "OPTIONS".equalsIgnoreCase(method);
    }
}
