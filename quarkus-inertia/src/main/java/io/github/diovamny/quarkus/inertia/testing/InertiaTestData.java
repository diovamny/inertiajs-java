package io.github.diovamny.quarkus.inertia.testing;

import java.util.Map;
import java.util.Objects;

import io.github.diovamny.quarkus.inertia.protocol.SharedDataRegistry;

/**
 * Test-only helpers to seed shared props before a page is rendered (A04).
 *
 * <p>This is the Quarkus counterpart of Laravel's {@code withSharedData}: it
 * prepares the {@link SharedDataRegistry} for the current request so the next
 * {@code inertia.render(...)} injects the seeded props into every page of the
 * visit. It uses {@link SharedDataRegistry#set(String, Object)} /
 * {@link SharedDataRegistry#setAll(Map)}, the same operations behind
 * {@code Inertia.share(...)}, so tests exercise the production path instead
 * of faking the page object. Keys seeded here are registered as shared (not
 * page-local) and are visible through {@link SharedDataRegistry#getShared()}.</p>
 *
 * <pre>{@code
 * @Inject SharedDataRegistry sharedData;
 *
 * InertiaTestData.withSharedData(sharedData, Map.of("auth", Map.of("name", "Alice")));
 * }</pre>
 */
public final class InertiaTestData {

    private InertiaTestData() {
    }

    /**
     * Seed one shared prop into the given registry.
     *
     * @param registry the {@link SharedDataRegistry} under test
     * @param key      the prop name
     * @param value    the prop value (may be {@code null})
     * @return the same registry, for chaining
     * @throws NullPointerException when {@code registry} or {@code key} is null
     */
    public static SharedDataRegistry withSharedData(SharedDataRegistry registry, String key, Object value) {
        Objects.requireNonNull(registry, "registry must not be null");
        Objects.requireNonNull(key, "key must not be null");
        registry.set(key, value);
        return registry;
    }

    /**
     * Seed several shared props into the given registry.
     *
     * @param registry the {@link SharedDataRegistry} under test
     * @param values   the entries to share (a {@code null} map is a no-op)
     * @return the same registry, for chaining
     * @throws NullPointerException when {@code registry} is null
     */
    public static SharedDataRegistry withSharedData(SharedDataRegistry registry, Map<String, Object> values) {
        Objects.requireNonNull(registry, "registry must not be null");
        if (values != null) {
            registry.setAll(values);
        }
        return registry;
    }
}
