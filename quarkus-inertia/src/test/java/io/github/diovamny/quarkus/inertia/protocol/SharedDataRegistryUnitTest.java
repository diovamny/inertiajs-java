package io.github.diovamny.quarkus.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.quarkus.inertia.api.ProvidesInertiaProperties;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.inject.Instance;

/** Pure unit coverage for the shared-data accumulator's fallback path. */
class SharedDataRegistryUnitTest {

    private SharedDataRegistry registry;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        registry = new SharedDataRegistry();
        var current = mock(CurrentVertxRequest.class);
        when(current.getCurrent()).thenReturn(null);
        registry.currentVertxRequest = current;
        var instance = (Instance<RoutingContext>) mock(Instance.class);
        when(instance.get()).thenReturn(null);
        registry.routingContext = instance;
    }

    @Test
    void storesAndFlushesSharedProps() {
        registry.set("a", 1);
        registry.setAll(Map.of("b", 2));
        assertThat(registry.get("a")).isEqualTo(1);
        assertThat(registry.getShared("b", "default")).isEqualTo(2);
        assertThat(registry.isEmpty()).isFalse();
        registry.flushShared();
        assertThat(registry.isEmpty()).isTrue();
        registry.clear();
        assertThat(registry.isEmpty()).isTrue();
    }

    @Test
    void tracksMetadataKeysAndRescuedProps() {
        registry.addDeferredPropGroup("default", List.of("stats"));
        registry.addOptionalProp("optional", () -> Uni.createFrom().item((Object) 1));
        assertThat(registry.hasOptionalProps()).isTrue();
        registry.addMergePropKey("items");
        registry.addPrependPropKey("items");
        registry.addDeepMergePropKey("deep");
        registry.addMatchPropKey("id");
        registry.merge("merged", List.of(1), false, "id");
        registry.addScrollProp("scroll", Map.of("page", 1));
        assertThat(registry.hasScrollProps()).isTrue();
        registry.addMeta("title", "Home");
        registry.addMeta(Map.of("description", "desc"));
        assertThat(registry.hasMeta()).isTrue();
        registry.addOncePropKey("notice", "custom");
        registry.addRescuedProp("rescued");
        registry.addRescuedProps(List.of("other"));
        assertThat(registry.hasRescuedProps()).isTrue();
        registry.markActuallyRescued("rescued");
        registry.setFlash("flash", "v");
        assertThat(registry.hasFlash()).isTrue();
    }

    @Test
    void acceptsSharedPropertyProviders() {
        var provider = mock(ProvidesInertiaProperties.class);
        when(provider.toInertiaProperties(org.mockito.ArgumentMatchers.any()))
            .thenReturn(Map.of("fromProvider", "yes"));
        registry.addSharedProvider(provider);
        assertThat(registry.isEmpty()).isFalse();
    }
}
