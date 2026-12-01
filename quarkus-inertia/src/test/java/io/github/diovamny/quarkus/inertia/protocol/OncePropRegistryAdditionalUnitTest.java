package io.github.diovamny.quarkus.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.inject.Instance;

/** Pure unit coverage for the once-prop registry's request fallback path. */
class OncePropRegistryAdditionalUnitTest {

    private OncePropRegistry registry;

    @BeforeEach
    void setUp() throws Exception {
        registry = new OncePropRegistry();
        var current = mock(CurrentVertxRequest.class);
        when(current.getCurrent()).thenReturn(null);
        set("currentVertxRequest", current);

        @SuppressWarnings("unchecked")
        var instance = (Instance<RoutingContext>) mock(Instance.class);
        when(instance.get()).thenReturn(null);
        set("routingContext", instance);
    }

    private void set(String name, Object value) throws Exception {
        var field = OncePropRegistry.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(registry, value);
    }

    @Test
    void storesAndDrainsOnceProps() {
        registry.set("notice", "hello");
        assertThat(registry.hasProps()).isTrue();
        assertThat(registry.isFresh("notice")).isFalse();
        registry.markFresh("notice");
        assertThat(registry.isFresh("notice")).isTrue();
        assertThat(registry.resolvedKeys()).containsExactly("notice");
        assertThat(registry.propKeys(Set.of("notice"))).containsExactly("notice");
        assertThat(registry.metadata()).containsKey("notice");
        assertThat(registry.exceptOnceKeys()).isEmpty();
        assertThat(registry.drain()).containsEntry("notice", "hello");
        assertThat(registry.hasProps()).isFalse();
    }

    @Test
    void exceptKeysAreOmittedButMetadataKept() {
        registry.set("flash", "value", "custom-key", null);
        assertThat(registry.drain(Set.of("custom-key"))).isEmpty();
        registry.set("flash", "value", "custom-key", null);
        assertThat(registry.metadata()).containsKey("custom-key");
    }

    @Test
    void lazyResolverAndExpiryAreSupported() {
        java.util.function.Supplier<Uni<Object>> resolver = () -> Uni.createFrom().item((Object) "lazy");
        registry.setLazy("lazy", resolver);
        registry.setLazy("custom", resolver, "tracking-key");
        registry.setLazy("expiring", resolver, "track-exp", Instant.now().minusSeconds(10));
        assertThat(registry.hasProps()).isTrue();
        assertThat(registry.drain()).containsKey("lazy");
    }

    @Test
    void emptyInputsAreHarmless() {
        assertThat(registry.propKeys(Set.of())).isEmpty();
        assertThat(registry.drain()).isEmpty();
        assertThat(registry.metadata()).isEmpty();
        assertThat(registry.exceptOnceKeys()).isEmpty();
        registry.markFresh("missing");
        assertThat(registry.isFresh("missing")).isFalse();
    }
}

