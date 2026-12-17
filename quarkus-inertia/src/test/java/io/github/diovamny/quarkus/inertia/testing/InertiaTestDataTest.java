package io.github.diovamny.quarkus.inertia.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.quarkus.inertia.protocol.SharedDataRegistry;

/** A04: {@code withSharedData} seeds the real per-request registry. */
class InertiaTestDataTest {

    private SharedDataRegistry registry;

    @BeforeEach
    void setUp() {
        // Sin contexto Vert.x ni CDI, getCurrent() devuelve `this` (fallback
        // para pruebas), así que set/get operan directamente sobre la
        // instancia bajo prueba.
        registry = new SharedDataRegistry();
    }

    @Test
    void seedsOneSharedProp() {
        var returned = InertiaTestData.withSharedData(registry, "auth", Map.of("name", "Alice"));

        assertThat(returned).isSameAs(registry);
        assertThat(registry.get("auth")).isEqualTo(Map.of("name", "Alice"));
        assertThat(registry.isShared("auth")).isTrue();
        assertThat(registry.getShared()).containsEntry("auth", Map.of("name", "Alice"));
        assertThat(registry.getSharedKeys()).containsExactly("auth");
    }

    @Test
    void seedsSeveralSharedPropsAndOverwritesPreviousValues() {
        var first = new LinkedHashMap<String, Object>();
        first.put("appName", "Inertia");
        first.put("auth", Map.of("name", "Alice"));

        InertiaTestData.withSharedData(registry, first);
        assertThat(registry.get("appName")).isEqualTo("Inertia");
        assertThat(registry.get("auth")).isEqualTo(Map.of("name", "Alice"));

        // Repeated seeding behaves like Inertia.share(...): later values win.
        InertiaTestData.withSharedData(registry, "appName", "Inertia 0.0.8");
        assertThat(registry.get("appName")).isEqualTo("Inertia 0.0.8");
        assertThat(registry.getSharedKeys()).containsExactlyInAnyOrder("appName", "auth");
    }

    @Test
    void nullValueIsSeededAsNullAndNullMapIsANoOp() {
        InertiaTestData.withSharedData(registry, "nullable", null);
        InertiaTestData.withSharedData(registry, (Map<String, Object>) null);

        // Distinct from an absent key: the key exists with a null value.
        assertThat(registry.isShared("nullable")).isTrue();
        assertThat(registry.getShared("nullable", "fallback")).isNull();
        assertThat(registry.getShared()).containsKey("nullable");
        assertThat(registry.getSharedKeys()).containsExactly("nullable");
    }

    @Test
    void rejectsNullRegistryAndNullKey() {
        assertThatThrownBy(() -> InertiaTestData.withSharedData(null, "auth", "value"))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> InertiaTestData.withSharedData(registry, null, "value"))
            .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> InertiaTestData.withSharedData(null, Map.of("a", 1)))
            .isInstanceOf(NullPointerException.class);
    }

    @Test
    void inertiaPageConvenienceDelegateSeedsTheSameRegistry() {
        var returned = InertiaPage.withSharedData(registry, Map.of("appName", "Inertia"));

        assertThat(returned).isSameAs(registry);
        assertThat(registry.getShared("appName", null)).isEqualTo("Inertia");
    }
}
