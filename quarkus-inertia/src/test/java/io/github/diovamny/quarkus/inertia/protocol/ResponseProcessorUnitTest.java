package io.github.diovamny.quarkus.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.quarkus.inertia.renderer.HtmlRenderer;
import io.github.diovamny.quarkus.inertia.response.JsonResponseProcessor;
import io.github.diovamny.quarkus.inertia.version.VersionProvider;
import io.github.diovamny.quarkus.inertia.vertx.ReactiveResponseWriter;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.ws.rs.core.Response;

/** Pure unit coverage for the HTTP response assembly (CDI beans are invisible to JaCoCo). */
class ResponseProcessorUnitTest {

    private PageObject page;
    private CurrentVertxRequest currentVertxRequest;
    private RoutingContext routingContext;
    private HttpServerRequest request;
    private ResponseProcessor processor;

    @BeforeEach
    void setUp() {
        var htmlRenderer = mock(HtmlRenderer.class);
        var jsonProcessor = mock(JsonResponseProcessor.class);
        currentVertxRequest = mock(CurrentVertxRequest.class);
        var versionProvider = mock(VersionProvider.class);
        var reactiveWriter = mock(ReactiveResponseWriter.class);

        page = mock(PageObject.class);
        routingContext = mock(RoutingContext.class);
        request = mock(HttpServerRequest.class);

        lenient().when(page.component()).thenReturn("Users/Index");
        lenient().when(page.version()).thenReturn("v1");
        lenient().when(page.url()).thenReturn("/users");
        lenient().when(page.props()).thenReturn(Map.of());
        lenient().when(htmlRenderer.render(page)).thenReturn(Uni.createFrom().item("<html></html>"));
        lenient().when(htmlRenderer.renderSync(any(), any())).thenReturn("<html></html>");
        lenient().when(jsonProcessor.serializeSync(page)).thenReturn("{}");
        lenient().when(jsonProcessor.write(any(PageObject.class), anyInt()))
            .thenReturn(Uni.createFrom().item(Response.ok().build()));
        lenient().when(jsonProcessor.writeSync(any(PageObject.class), anyInt()))
            .thenReturn(Response.ok().build());
        lenient().when(versionProvider.getVersion()).thenReturn("v1");
        lenient().when(reactiveWriter.write(any())).thenAnswer(inv -> Uni.createFrom().item("written"));
        when(currentVertxRequest.getCurrent()).thenReturn(routingContext);
        lenient().when(routingContext.request()).thenReturn(request);
        lenient().when(request.method()).thenReturn(HttpMethod.GET);
        // H06: the conflict target is composed from the resolved public origin
        // plus the original request URL, so the request must expose them.
        lenient().when(request.scheme()).thenReturn("http");
        lenient().when(request.authority())
            .thenReturn(io.vertx.core.net.HostAndPort.create("localhost", 80));
        lenient().when(request.uri()).thenReturn("/users");

        processor = new ResponseProcessor(htmlRenderer, jsonProcessor, currentVertxRequest,
            versionProvider, reactiveWriter,
            mock(io.github.diovamny.quarkus.inertia.config.InertiaConfig.class));
    }

    @Test
    void regularDocumentVisitRendersHtml() {
        when(request.getHeader("X-Inertia")).thenReturn(null);
        var response = processor.processSync(page);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeaderString("Vary")).contains("X-Inertia");
    }

    @Test
    void inertiaVisitWritesJson() {
        when(request.getHeader("X-Inertia")).thenReturn("true");
        when(request.getHeader("X-Inertia-Version")).thenReturn("v1");
        var response = processor.processSync(page);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void staleVersionReturnsConflict() {
        when(request.getHeader("X-Inertia")).thenReturn("true");
        when(request.getHeader("X-Inertia-Version")).thenReturn("stale");
        var response = processor.processSync(page);
        assertThat(response.getStatus()).isEqualTo(409);
        // H06: an absolute public URL (origin + original path, port included) so a
        // stale client is told which origin to navigate to.
        assertThat(response.getHeaderString("X-Inertia-Location"))
            .isEqualTo("http://localhost:80/users");
    }

    @Test
    void reactiveDocumentAndInertiaVisitsDelegate() {
        when(request.getHeader("X-Inertia")).thenReturn(null);
        assertThat(processor.process(page).await().indefinitely()).isNotNull();
        when(request.getHeader("X-Inertia")).thenReturn("true");
        when(request.getHeader("X-Inertia-Version")).thenReturn("v1");
        assertThat(processor.process(page).await().indefinitely()).isNotNull();
    }
}
