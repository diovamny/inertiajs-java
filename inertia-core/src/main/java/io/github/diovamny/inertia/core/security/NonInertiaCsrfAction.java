package io.github.diovamny.inertia.core.security;

/**
 * Policy for state-changing requests that are not Inertia visits and therefore
 * fall outside the adapter's CSRF responsibility.
 *
 * <p>The default {@link #PASS_THROUGH} keeps the adapter scoped to Inertia
 * protocol traffic; native framework security mechanisms own every other
 * endpoint. {@link #REJECT_419} is an opt-in for applications that deliberately
 * delegate all state-changing validation to the adapter pre-handler.</p>
 */
public enum NonInertiaCsrfAction {
    PASS_THROUGH,
    REJECT_419;

    /** Parse a configured value; unknown or blank values fall back to pass-through. */
    public static NonInertiaCsrfAction parse(String value) {
        if ("reject-419".equalsIgnoreCase(value) || "REJECT_419".equals(value)) {
            return REJECT_419;
        }
        return PASS_THROUGH;
    }
}
