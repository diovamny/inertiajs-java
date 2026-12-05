package io.github.diovamny.quarkus.inertia.protocol;

/** Raised when the JPA guardrail is configured with {@code mode=error}. */
public class InertiaJpaSerializationException extends RuntimeException {

    public InertiaJpaSerializationException(String message) {
        super(message);
    }
}
