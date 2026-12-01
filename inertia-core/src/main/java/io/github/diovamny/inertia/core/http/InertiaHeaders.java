package io.github.diovamny.inertia.core.http;

/** Canonical header names shared by both adapters (Inertia v3.11). */
public final class InertiaHeaders {

    public static final String X_INERTIA = "X-Inertia";
    public static final String X_INERTIA_VERSION = "X-Inertia-Version";
    public static final String X_INERTIA_PARTIAL_COMPONENT = "X-Inertia-Partial-Component";
    public static final String X_INERTIA_PARTIAL_DATA = "X-Inertia-Partial-Data";
    public static final String X_INERTIA_PARTIAL_EXCEPT = "X-Inertia-Partial-Except";
    public static final String X_INERTIA_ERROR_BAG = "X-Inertia-Error-Bag";
    public static final String X_SOCKET_ID = "X-Socket-Id";

    private InertiaHeaders() {
    }
}
