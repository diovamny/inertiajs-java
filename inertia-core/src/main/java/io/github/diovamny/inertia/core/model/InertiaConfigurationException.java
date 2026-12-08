package io.github.diovamny.inertia.core.model;

/**
 * Thrown when an Inertia prop is configured with incompatible capabilities
 * (for example {@code live} combined with {@code merge} or {@code scroll}).
 *
 * <p>This is a programming/configuration error and fails the request instead
 * of silently choosing one capability.</p>
 */
public class InertiaConfigurationException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    public InertiaConfigurationException(String message) {
        super(message);
    }
}
