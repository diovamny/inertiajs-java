package io.github.diovamny.quarkus.inertia.protocol;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;

import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.version.VersionProvider;
import io.github.diovamny.quarkus.inertia.response.JsonResponseProcessor;
import io.github.diovamny.quarkus.inertia.renderer.HtmlRenderer;
import io.github.diovamny.quarkus.inertia.vertx.ReactiveResponseWriter;

/** H06 (Quarkus): the version conflict answers 409 with an absolute location. */
class H06VersioningQuarkusUnitTest {

    private InertiaConfig config;
    private HttpServerRequest httpRequest;
    private RoutingContext routingContext;
    private VersionProvider versionProvider;
    private JsonResponseProcessor jsonProcessor;
    private ResponseProcessor processor;

    @BeforeEach
    void setUp() {
        config = mock(InertiaConfig.class);
        lenient().when(config.camelizeProps()).thenReturn(false);
        lenient().when(config.alwaysIncludeErrors()).thenReturn(false);
        lenient().when(config.versionRequireClientHeader()).thenReturn(false);
        lenient().when(config.serverOrigin()).thenReturn(Optional.empty());
        lenient().when(config.maxPageBytes()).thenReturn(10_000_000L);
        lenient().when(config.pageSizeWarningBytes()).thenReturn(8_000_000L);
        lenient().when(config.encryptHistory()).thenReturn(false);

        httpRequest = mock(HttpServerRequest.class);
        routingContext = mock(RoutingContext.class);
        lenient().when(routingContext.request()).thenReturn(httpRequest);

        versionProvider = mock(VersionProvider.class);
        lenient().when(versionProvider.getVersion()).thenReturn("current-version");

        jsonProcessor = mock(JsonResponseProcessor.class);
        lenient().when(jsonProcessor.serializeSync(any())).thenReturn("{}");

        var currentVertxRequest = mock(CurrentVertxRequest.class);
        lenient().when(currentVertxRequest.getCurrent()).thenReturn(routingContext);
        processor = new ResponseProcessor(
            mock(HtmlRenderer.class), jsonProcessor, currentVertxRequest,
            versionProvider, mock(ReactiveResponseWriter.class), config);
    }

    @Test
    void staleVersionIs409WithAbsoluteLocationFromRequest() {
        lenient().when(httpRequest.method()).thenReturn(io.vertx.core.http.HttpMethod.GET);
        lenient().when(httpRequest.getHeader("X-Inertia")).thenReturn("true");
        lenient().when(httpRequest.getHeader("X-Inertia-Version")).thenReturn("stale");
        lenient().when(httpRequest.scheme()).thenReturn("http");
        lenient().when(httpRequest.authority()).thenReturn(
            io.vertx.core.net.HostAndPort.create("localhost", 8081));
        lenient().when(httpRequest.uri()).thenReturn("/orders");
        lenient().when(httpRequest.query()).thenReturn(null);

        var page = new PageObject("Users/Index", java.util.Map.of(),
            "/orders", "current-version");

        var response = processor.processSync(page);

        org.junit.jupiter.api.Assertions.assertEquals(409, response.getStatus());
        org.junit.jupiter.api.Assertions.assertEquals(
            "http://localhost:8081/orders",
            response.getHeaderString("X-Inertia-Location"));
    }

    @Test
    void configuredOriginWinsOverRequest() {
        lenient().when(config.serverOrigin()).thenReturn(Optional.of("https://app.example.com/"));
        lenient().when(httpRequest.method()).thenReturn(io.vertx.core.http.HttpMethod.GET);
        lenient().when(httpRequest.getHeader("X-Inertia")).thenReturn("true");
        lenient().when(httpRequest.getHeader("X-Inertia-Version")).thenReturn("stale");
        lenient().when(httpRequest.scheme()).thenReturn("http");
        lenient().when(httpRequest.authority()).thenReturn(
            io.vertx.core.net.HostAndPort.create("localhost", 8081));
        lenient().when(httpRequest.uri()).thenReturn("/orders");
        lenient().when(httpRequest.query()).thenReturn(null);

        var page = new PageObject("Users/Index", java.util.Map.of(),
            "/orders", "current-version");

        var response = processor.processSync(page);

        org.junit.jupiter.api.Assertions.assertEquals(409, response.getStatus());
        org.junit.jupiter.api.Assertions.assertEquals(
            "https://app.example.com/orders",
            response.getHeaderString("X-Inertia-Location"));
    }

    @Test
    void matchingVersionIsNotConflict() {
        lenient().when(jsonProcessor.writeSync(any(), org.mockito.ArgumentMatchers.anyInt()))
            .thenReturn(jakarta.ws.rs.core.Response.ok("{}").build());
        lenient().when(httpRequest.method()).thenReturn(io.vertx.core.http.HttpMethod.GET);
        lenient().when(httpRequest.getHeader("X-Inertia")).thenReturn("true");
        lenient().when(httpRequest.getHeader("X-Inertia-Version")).thenReturn("current-version");

        var page = new PageObject("Users/Index", java.util.Map.of(),
            "/orders", "current-version");

        var response = processor.processSync(page);

        org.junit.jupiter.api.Assertions.assertNotEquals(409, response.getStatus());
    }
}
