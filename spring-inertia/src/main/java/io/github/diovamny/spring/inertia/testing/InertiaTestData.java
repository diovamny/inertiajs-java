package io.github.diovamny.spring.inertia.testing;

import java.util.Map;
import java.util.Objects;

import io.github.diovamny.spring.inertia.protocol.SharedDataRegistry;

/**
 * Test-only helpers to seed shared props before a page is rendered (A04).
 *
 * <p>This is the Spring counterpart of Laravel's {@code withSharedData}: it
 * prepares the request-scoped {@link SharedDataRegistry} so the next
 * {@code inertia.render(...)} injects the seeded props into every page of the
 * visit. It deliberately writes into the same registry the real
 * {@code Inertia.share(...)} facade uses, so tests exercise the production
 * path instead of faking the page object.</p>
 *
 * <p>The registry is returned for chaining. Both overloads are safe to call
 * repeatedly: later values overwrite earlier ones for the same key, exactly
 * like {@code Inertia.share(...)}.</p>
 *
 * <pre>{@code
 * @Autowired SharedDataRegistry sharedData;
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
     * @param registry the request-scoped {@link SharedDataRegistry} under test
     * @param key      the prop name
     * @param value    the prop value (may be {@code null})
     * @return the same registry, for chaining
     * @throws NullPointerException when {@code registry} or {@code key} is null
     */
    public static SharedDataRegistry withSharedData(SharedDataRegistry registry, String key, Object value) {
        Objects.requireNonNull(registry, "registry must not be null");
        Objects.requireNonNull(key, "key must not be null");
        registry.setSharedProp(key, value);
        return registry;
    }

    /**
     * Seed several shared props into the given registry.
     *
     * @param registry the request-scoped {@link SharedDataRegistry} under test
     * @param values   the entries to share (a {@code null} map is a no-op)
     * @return the same registry, for chaining
     * @throws NullPointerException when {@code registry} is null
     */
    public static SharedDataRegistry withSharedData(SharedDataRegistry registry, Map<String, Object> values) {
        Objects.requireNonNull(registry, "registry must not be null");
        if (values != null) {
            registry.setSharedProps(values);
        }
        return registry;
    }
}
