package io.github.diovamny.spring.inertia.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.diovamny.spring.inertia.protocol.SharedDataRegistry;

/** A04: {@code withSharedData} seeds the real request-scoped registry. */
class InertiaTestDataTest {

    @Test
    void seedsOneSharedProp() {
        var registry = new SharedDataRegistry();

        var returned = InertiaTestData.withSharedData(registry, "auth", Map.of("name", "Alice"));

        assertSame(registry, returned);
        assertEquals(Map.of("name", "Alice"), registry.sharedProp("auth"));
        assertEquals(1, registry.sharedProps().size());
    }

    @Test
    void seedsSeveralSharedPropsAndOverwritesPreviousValues() {
        var registry = new SharedDataRegistry();
        var first = new LinkedHashMap<String, Object>();
        first.put("appName", "Inertia");
        first.put("auth", Map.of("name", "Alice"));

        InertiaTestData.withSharedData(registry, first);
        assertEquals("Inertia", registry.sharedProp("appName"));
        assertEquals(Map.of("name", "Alice"), registry.sharedProp("auth"));

        // Repeated seeding behaves like Inertia.share(...): later values win.
        InertiaTestData.withSharedData(registry, "appName", "Inertia 0.0.8");
        assertEquals("Inertia 0.0.8", registry.sharedProp("appName"));
        assertEquals(2, registry.sharedProps().size());
    }

    @Test
    void nullValueIsSeededAsNullAndNullMapIsANoOp() {
        var registry = new SharedDataRegistry();

        InertiaTestData.withSharedData(registry, "nullable", null);
        InertiaTestData.withSharedData(registry, (Map<String, Object>) null);

        // Distinct from an absent key: the key exists with a null value.
        assertNull(registry.sharedProp("nullable"));
        assertEquals(true, registry.sharedProps().containsKey("nullable"));
        assertEquals(1, registry.sharedProps().size());
    }

    @Test
    void rejectsNullRegistryAndNullKey() {
        assertThrows(NullPointerException.class,
            () -> InertiaTestData.withSharedData(null, "auth", "value"));
        assertThrows(NullPointerException.class,
            () -> InertiaTestData.withSharedData(new SharedDataRegistry(), null, "value"));
        assertThrows(NullPointerException.class,
            () -> InertiaTestData.withSharedData(null, Map.of("a", 1)));
    }

    @Test
    void inertiaPageConvenienceDelegateSeedsTheSameRegistry() {
        var registry = new SharedDataRegistry();

        var returned = InertiaPage.withSharedData(registry, Map.of("appName", "Inertia"));

        assertSame(registry, returned);
        assertEquals("Inertia", registry.sharedProp("appName"));
    }
}
