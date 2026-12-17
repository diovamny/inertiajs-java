package io.github.diovamny.quarkus.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.version.VersionProvider;

/** H02 (page wins over shared) and H05 (camelCase selection) on Quarkus. */
class H02H05QuarkusRegressionTest {

    private PageObjectBuilder builder;
    private SharedDataRegistry sharedData;
    private HttpServerRequest httpRequest;
    private InertiaConfig config;

    @BeforeEach
    void setUp() {
        sharedData = new SharedDataRegistry();
        var versionProvider = mock(VersionProvider.class);
        when(versionProvider.getVersion()).thenReturn("1.0.0");
        var flashStore = mock(FlashStore.class);
        when(flashStore.hasData()).thenReturn(false);
        config = mock(InertiaConfig.class);
        when(config.encryptHistory()).thenReturn(false);
        when(config.camelizeProps()).thenReturn(true);
        when(config.alwaysIncludeErrors()).thenReturn(false);
        var routingContext = mock(RoutingContext.class);
        httpRequest = mock(HttpServerRequest.class);
        when(routingContext.request()).thenReturn(httpRequest);
        var currentVertxRequest = mock(CurrentVertxRequest.class);
        when(currentVertxRequest.getCurrent()).thenReturn(routingContext);
        builder = new PageObjectBuilder(sharedData, versionProvider, new PartialReloadProcessor(),
            new OncePropRegistry(), new MergePropProcessor(), flashStore, currentVertxRequest, config);
    }

    private void partial(String component, String data, String except) {
        when(httpRequest.getHeader("X-Inertia-Partial-Component")).thenReturn(component);
        when(httpRequest.getHeader("X-Inertia-Partial-Data")).thenReturn(data);
        when(httpRequest.getHeader("X-Inertia-Partial-Except")).thenReturn(except);
    }

    @Test
    void pageDeclarationWinsOverSharedValueOnFullVisit() {
        sharedData.set("title", "General");
        var page = builder.build("Page", Map.of("title", "Pedidos"), false).await().indefinitely();

        assertThat(page.props()).containsEntry("title", "Pedidos");
    }

    @Test
    void camelCaseOnlyResolvesSnakeCaseSupplierExactlyOnce() {
        var calls = new AtomicInteger();
        Supplier<Uni<Object>> supplier = () -> {
            calls.incrementAndGet();
            return Uni.createFrom().item(42);
        };
        partial("Page", "salesTotal", null);

        var page = builder.build("Page", Map.of("sales_total", supplier), true).await().indefinitely();

        assertThat(calls).hasValue(1);
        assertThat(page.props()).containsEntry("salesTotal", 42);
        assertThat(page.props()).doesNotContainKey("sales_total");
    }
}
