package io.github.diovamny.quarkus.inertia.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.quarkus.inertia.api.ProvidesInertiaProperties;
import io.github.diovamny.quarkus.inertia.protocol.PageObjectBuilder;
import io.github.diovamny.quarkus.inertia.protocol.SharedDataRegistry;
import io.github.diovamny.quarkus.inertia.spi.InertiaSharedDataContributor;
import io.github.diovamny.quarkus.inertia.vertx.ReactiveResponseWriter;

/** P1-2 (3): page-local merge/prepend/always don't contaminate sharedProps; sharedProviders register. */
class SharedPropsSeparationQuarkusTest {

    private static SharedDataRegistry registry() {
        return new SharedDataRegistry();
    }

    private static InertiaImpl inertiaWith(SharedDataRegistry sharedData) {
        return new InertiaImpl(
            mock(PageObjectBuilder.class),
            mock(io.github.diovamny.quarkus.inertia.protocol.ResponseProcessor.class),
            sharedData, null, null, null, null, null, null, null,
            mock(ReactiveResponseWriter.class));
    }

    @Test
    void pageLocalMergePrependAlwaysDoNotRegisterSharedKeys() {
        var registry = registry();
        var inertia = inertiaWith(registry);

        inertia.merge("merged", List.of(1), false);
        inertia.prepend("prepended", List.of(1));
        inertia.always("alwaysKey", "v");

        var sharedKeys = registry.getSharedKeys();
        assertThat(sharedKeys).doesNotContain("merged", "prepended", "alwaysKey");
    }

    @Test
    void sharedProvidersRegisterSharedKeys() {
        var registry = registry();
        var inertia = inertiaWith(registry);

        ProvidesInertiaProperties provider = ctx -> Map.of("providerKey", 1);
        inertia.share(provider);

        // Provider-contributed keys are registered when `injectSharedProviders`
        // runs during page assembly; `addSharedProvider` registers the provider.
        assertThat(registry.getSharedProviders()).hasSize(1);
    }

    @Test
    void renderVertxRunsSharedContributors() {
        var sharedData = mock(SharedDataRegistry.class);

        var pageBuilder = mock(PageObjectBuilder.class);
        when(pageBuilder.buildSync(any(), any())).thenReturn(mock(PageObject.class));
        var responseProcessor = mock(io.github.diovamny.quarkus.inertia.protocol.ResponseProcessor.class);
        when(responseProcessor.processSync(any())).thenReturn(mock(Response.class));
        var reactiveWriter = mock(ReactiveResponseWriter.class);

        var inertia = new InertiaImpl(
            pageBuilder, responseProcessor, sharedData, null, null, null, null, null, null, null, reactiveWriter);

        var calls = new AtomicInteger();
        InertiaSharedDataContributor contributor = rc -> {
            calls.incrementAndGet();
            return Map.of("fromContributor", 1);
        };

        @SuppressWarnings("unchecked")
        var contributors = (Instance<InertiaSharedDataContributor>) mock(Instance.class);
        when(contributors.isUnsatisfied()).thenReturn(false);
        when(contributors.iterator()).thenReturn(List.of(contributor).iterator());
        inertia.sharedContributors = contributors;

        var rc = mock(io.vertx.ext.web.RoutingContext.class);
        inertia.renderVertx(rc, "Dashboard", Map.of());

        assertThat(calls).hasValue(1);
        verify(sharedData).setAll(Map.of("fromContributor", 1));
    }

    @Test
    void renderVertxNoContributorsDoesNotFail() {
        var sharedData = mock(SharedDataRegistry.class);
        var pageBuilder = mock(PageObjectBuilder.class);
        when(pageBuilder.buildSync(any(), any())).thenReturn(mock(PageObject.class));
        var responseProcessor = mock(io.github.diovamny.quarkus.inertia.protocol.ResponseProcessor.class);
        when(responseProcessor.processSync(any())).thenReturn(mock(Response.class));
        var reactiveWriter = mock(ReactiveResponseWriter.class);

        var inertia = new InertiaImpl(
            pageBuilder, responseProcessor, sharedData, null, null, null, null, null, null, null, reactiveWriter);

        @SuppressWarnings("unchecked")
        var contributors = (Instance<InertiaSharedDataContributor>) mock(Instance.class);
        when(contributors.isUnsatisfied()).thenReturn(true);
        inertia.sharedContributors = contributors;

        inertia.renderVertx(mock(io.vertx.ext.web.RoutingContext.class), "Dashboard", Map.of());
    }
}
