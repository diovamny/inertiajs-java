package io.github.diovamny.spring.inertia.protocol;

/**
 * Raised when a raw JPA entity/proxy is detected in Inertia props and the
 * guardrail is configured with {@code mode=error}. Failing fast keeps a
 * serialization hazard from reaching production or CI silently.
 */
public class InertiaJpaSerializationException extends RuntimeException {

    public InertiaJpaSerializationException(String message) {
        super(message);
    }
}
