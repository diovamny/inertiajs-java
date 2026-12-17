package io.github.diovamny.inertia.core.spi;

import java.util.Set;

/**
 * Optional capability for shared-data providers that can declare which prop
 * keys they contribute.
 *
 * <p>The core builders cannot know the keys of a plain
 * {@code ProvidesInertiaProperties} without invoking it. A provider that
 * implements this interface lets the builder skip the invocation entirely
 * when every declared key is already present on the page (H02.3), so an
 * expensive shared provider is not run for a locally overridden value.</p>
 *
 * <p>Returning {@code null} (the default) preserves legacy behaviour: the
 * provider is always invoked.</p>
 */
public interface KeyedSharedProvider {

    /**
     * Keys this provider would contribute.
     *
     * @return the declared keys, or {@code null} when unknown
     */
    default Set<String> declaredKeys() {
        return null;
    }
}
