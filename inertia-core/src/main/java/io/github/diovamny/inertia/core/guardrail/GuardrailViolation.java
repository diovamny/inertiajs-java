package io.github.diovamny.inertia.core.guardrail;

/**
 * A diagnostic finding produced by a {@link PropGuardrail}. It is intentionally
 * descriptive: the adapter never rewrites props based on a violation.
 *
 * @param propKey top-level prop key that triggered the finding
 * @param targetClassName class that triggered the finding
 * @param severity whether the finding is a warning or a hard error
 * @param code stable diagnostic code, e.g. {@code INERTIA-JPA-001}
 * @param message human-readable message
 * @param remediationAdvice concrete next step for the developer
 */
public record GuardrailViolation(
        String propKey,
        String targetClassName,
        ViolationSeverity severity,
        String code,
        String message,
        String remediationAdvice) {

    /** Severity of a guardrail finding. */
    public enum ViolationSeverity {
        WARN,
        ERROR
    }
}
