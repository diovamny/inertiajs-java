package io.github.diovamny.inertia.core.compat;

/** Raised when a root template still uses the legacy v1/v2 bootstrap markup. */
public class InertiaLegacyTemplateException extends IllegalArgumentException {

    public InertiaLegacyTemplateException(String message) {
        super(message);
    }
}
