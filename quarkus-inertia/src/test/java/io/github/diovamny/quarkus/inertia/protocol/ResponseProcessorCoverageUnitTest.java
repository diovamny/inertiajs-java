package io.github.diovamny.quarkus.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.quarkus.inertia.renderer.HtmlRenderer;
import io.github.diovamny.quarkus.inertia.response.JsonResponseProcessor;
import io.github.diovamny.quarkus.inertia.version.VersionProvider;
import io.github.diovamny.quarkus.inertia.vertx.ReactiveResponseWriter;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.smallrye.mutiny.Uni;
import io.vertx.core.Context;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.ws.rs.core.Response;

/** Covers the request-context branches of the HTTP response assembly. */
class ResponseProcessorCoverageUnitTest {

    private static Vertx vertx;
    private Context context;
    private PageObject page;
    private HtmlRenderer htmlRenderer;
    private JsonResponseProcessor jsonProcessor;
    private CurrentVertxRequest currentVertxRequest;
    private VersionProvider versionProvider;
    private io.github.diovamny.quarkus.inertia.config.InertiaConfig config;
    private ResponseProcessor processor;

    @BeforeAll
    static void startVertx() {
        vertx = Vertx.vertx();
    }

    @AfterAll
    static void stopVertx() {
        vertx.close();
    }

    @BeforeEach
    void setUp() {
        context = vertx.getOrCreateContext();
        onContext(() -> {
            context.putLocal("inertia-request", false);
            context.putLocal("inertia-precognition", false);
            context.putLocal("inertia-prefetch", false);
            context.putLocal("request-method", "GET");
            context.removeLocal("inertia-version");
            context.removeLocal("inertia-page-status");
            return null;
        });

        htmlRenderer = mock(HtmlRenderer.class);
        jsonProcessor = mock(JsonResponseProcessor.class);
        currentVertxRequest = mock(CurrentVertxRequest.class);
        versionProvider = mock(VersionProvider.class);
        var reactiveWriter = mock(ReactiveResponseWriter.class);

        page = mock(PageObject.class);
        lenient().when(page.component()).thenReturn("Users/Index");
        lenient().when(page.version()).thenReturn("v1");
        lenient().when(page.url()).thenReturn("/users");
        lenient().when(page.props()).thenReturn(Map.of());

        lenient().when(htmlRenderer.render(page))
            .thenReturn(Uni.createFrom().item("<html></html>"));
        lenient().when(htmlRenderer.renderSync(any(), any())).thenReturn("<html></html>");
        lenient().when(jsonProcessor.serializeSync(page)).thenReturn("{}");
        lenient().when(jsonProcessor.write(any(PageObject.class), anyInt()))
            .thenAnswer(inv -> Uni.createFrom().item(
                Response.status((Integer) inv.getArgument(1)).build()));
        lenient().when(jsonProcessor.writeSync(any(PageObject.class), anyInt()))
            .thenAnswer(inv -> Response.status((Integer) inv.getArgument(1)).build());
        lenient().when(versionProvider.getVersion()).thenReturn("v1");
        lenient().when(reactiveWriter.write(any())).thenAnswer(
            inv -> Uni.createFrom().item((Object) inv.getArgument(0)));

        config = mock(io.github.diovamny.quarkus.inertia.config.InertiaConfig.class);
        processor = new ResponseProcessor(htmlRenderer, jsonProcessor, currentVertxRequest,
            versionProvider, reactiveWriter,
            config);
    }

    private <T> T onContext(Callable<T> action) {
        var future = new CompletableFuture<T>();
        context.runOnContext(ignored -> {
            try {
                future.complete(action.call());
            } catch (Throwable failure) {
                future.completeExceptionally(failure);
            }
        });
        return future.orTimeout(10, TimeUnit.SECONDS).join();
    }

    private Object awaitOnContext(Callable<Uni<Object>> action) {
        return onContext(() -> action.call().await().indefinitely());
    }

    @Test
    void reactivePrecognitionWithErrorsReturns422() {
        var response = (Response) awaitOnContext(() -> {
            context.putLocal("inertia-precognition", true);
            when(page.props()).thenReturn(Map.of("errors", Map.of("email", "invalid")));
            return processor.process(page);
        });

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getHeaderString("Precognition")).isEqualTo("true");
        assertThat(response.getHeaderString("Vary")).contains("Precognition");
    }

    @Test
    void syncPrecognitionWithErrorsReturns422() {
        var response = onContext(() -> {
            context.putLocal("inertia-precognition", true);
            when(page.props()).thenReturn(Map.of("errors", Map.of("email", "invalid")));
            return processor.processSync(page);
        });
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getEntity()).isEqualTo(Map.of("errors", Map.of("email", "invalid")));
    }

    @Test
    void precognitionWithoutErrorsReturnsNoContent() {
        var reactive = (Response) awaitOnContext(() -> {
            context.putLocal("inertia-precognition", true);
            when(page.props()).thenReturn(Map.of());
            return processor.process(page);
        });
        assertThat(reactive.getStatus()).isEqualTo(204);
        assertThat(reactive.getHeaderString("Precognition-Success")).isEqualTo("true");

        var sync = onContext(() -> {
            context.putLocal("inertia-precognition", true);
            when(page.props()).thenReturn(Map.of());
            return processor.processSync(page);
        });
        assertThat(sync.getStatus()).isEqualTo(204);
        assertThat(sync.getHeaderString("Precognition-Success")).isEqualTo("true");
    }

    @Test
    void contextFlagsDriveInertiaGetVersionAndStatus() {
        var response = onContext(() -> {
            context.putLocal("inertia-request", true);
            context.putLocal("request-method", "POST");
            context.putLocal("inertia-version", "v1");
            context.putLocal("inertia-page-status", 201);
            return processor.processSync(page);
        });
        assertThat(response.getStatus()).isEqualTo(201);
    }

    @Test
    void reactiveContextFlagsAndStaleVersion() {
        when(page.version()).thenReturn("v2");
        var stale = (Response) awaitOnContext(() -> {
            context.putLocal("inertia-request", true);
            context.putLocal("request-method", "GET");
            context.putLocal("inertia-version", "v1");
            return processor.process(page);
        });
        assertThat(stale.getStatus()).isEqualTo(409);
        // The conflict target is absolute when a Vert.x request is available
        // (H06); with no request present the path alone is still the target.
        assertThat(stale.getHeaderString("X-Inertia-Location")).endsWith("/users");
    }

    @Test
    void prefetchWithStaleVersionIsAlsoConflict() {
        when(page.version()).thenReturn("v2");
        var response = (Response) awaitOnContext(() -> {
            context.putLocal("inertia-request", true);
            context.putLocal("request-method", "GET");
            context.putLocal("inertia-version", "v1");
            context.putLocal("inertia-prefetch", true);
            return processor.process(page);
        });
        // H06: the blanket prefetch exemption was removed. A stale prefetch
        // answers 409 and it is the client that decides what to do with a
        // response received in the background.
        assertThat(response.getStatus()).isEqualTo(409);
    }

    @Test
    void nonInertiaDocumentWithExplicitStatusKeepsIt() {
        var reactive = (Response) awaitOnContext(() -> {
            context.putLocal("inertia-request", false);
            context.putLocal("inertia-page-status", 201);
            return processor.process(page);
        });
        assertThat(reactive.getStatus()).isEqualTo(201);

        var sync = onContext(() -> {
            context.putLocal("inertia-request", false);
            context.putLocal("inertia-page-status", 201);
            return processor.processSync(page);
        });
        assertThat(sync.getStatus()).isEqualTo(201);
        assertThat(sync.getEntity()).isEqualTo("<html></html>");
    }

    @Test
    void missingRequestFallsBackToDefaults() {
        when(currentVertxRequest.getCurrent()).thenReturn(null);
        var response = processor.processSync(page);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void requestResolutionFailureFallsBackToDocument() {
        when(currentVertxRequest.getCurrent()).thenThrow(new IllegalStateException("no request"));
        var response = processor.processSync(page);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getEntity()).isEqualTo("<html></html>");
    }

    @Test
    void headerFallbacksCoverRequestAndHeaders() {
        var routing = mock(RoutingContext.class);
        var request = mock(HttpServerRequest.class);
        when(currentVertxRequest.getCurrent()).thenReturn(routing);
        when(routing.request()).thenReturn(request);
        when(request.method()).thenReturn(HttpMethod.POST);
        when(request.getHeader("X-Inertia")).thenReturn("TRUE");
        when(request.getHeader("X-Inertia-Version")).thenReturn("v1");

        var response = processor.processSync(page);
        assertThat(response.getStatus()).isEqualTo(200);

        when(request.getHeader("X-Inertia")).thenReturn("false");
        var document = processor.processSync(page);
        assertThat(document.getEntity()).isEqualTo("<html></html>");
    }

    @Test
    void mutatingRequestHelperCoversContextAndRequestBranches() throws Exception {
        Method mutating = ResponseProcessor.class.getDeclaredMethod("isMutatingRequest");
        mutating.setAccessible(true);

        assertThat(onContext(() -> {
            context.putLocal("request-method", "PATCH");
            return (Boolean) mutating.invoke(processor);
        })).isTrue();

        assertThat(onContext(() -> {
            context.putLocal("request-method", "GET");
            return (Boolean) mutating.invoke(processor);
        })).isFalse();

        var routing = mock(RoutingContext.class);
        var request = mock(HttpServerRequest.class);
        when(currentVertxRequest.getCurrent()).thenReturn(routing);
        when(routing.request()).thenReturn(request);
        when(request.method()).thenReturn(HttpMethod.DELETE);
        assertThat(onContext(() -> {
            context.removeLocal("request-method");
            return (Boolean) mutating.invoke(processor);
        })).isTrue();

        when(request.method()).thenReturn(HttpMethod.GET);
        assertThat(onContext(() -> (Boolean) mutating.invoke(processor))).isFalse();
    }

    @Test
    void strictPolicyMissingClientHeaderIs409() {
        when(config.versionRequireClientHeader()).thenReturn(true);
        when(page.version()).thenReturn("v1");
        var response = (Response) awaitOnContext(() -> {
            context.putLocal("inertia-request", true);
            context.putLocal("request-method", "GET");
            context.removeLocal("inertia-version");
            return processor.process(page);
        });
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeaderString("X-Inertia-Location")).isEqualTo("/users");
    }

    @Test
    void strictPolicyBlankClientHeaderIs409() {
        when(config.versionRequireClientHeader()).thenReturn(true);
        when(page.version()).thenReturn("v1");
        var response = (Response) awaitOnContext(() -> {
            context.putLocal("inertia-request", true);
            context.putLocal("request-method", "GET");
            context.putLocal("inertia-version", "   ");
            return processor.process(page);
        });
        assertThat(response.getStatus()).isEqualTo(409);
    }

    @Test
    void strictPolicyMatchingClientHeaderIsOk() {
        when(config.versionRequireClientHeader()).thenReturn(true);
        when(page.version()).thenReturn("v1");
        var response = (Response) awaitOnContext(() -> {
            context.putLocal("inertia-request", true);
            context.putLocal("request-method", "GET");
            context.putLocal("inertia-version", "v1");
            return processor.process(page);
        });
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void nonStrictPolicyMissingClientHeaderIsOk() {
        // default config returns false for versionRequireClientHeader
        when(page.version()).thenReturn("v1");
        var response = (Response) awaitOnContext(() -> {
            context.putLocal("inertia-request", true);
            context.putLocal("request-method", "GET");
            context.removeLocal("inertia-version");
            return processor.process(page);
        });
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void strictPolicyPrefetchWithMissingVersionIsConflict() {
        when(config.versionRequireClientHeader()).thenReturn(true);
        when(page.version()).thenReturn("v1");
        var response = (Response) awaitOnContext(() -> {
            context.putLocal("inertia-request", true);
            context.putLocal("request-method", "GET");
            context.putLocal("inertia-prefetch", true);
            context.removeLocal("inertia-version");
            return processor.process(page);
        });
        // Strict mode means an absent client version is stale, prefetch or not
        // (H06): the server must report the conflict either way.
        assertThat(response.getStatus()).isEqualTo(409);
    }

    @Test
    void strictPolicyNonGetNever409() {
        when(config.versionRequireClientHeader()).thenReturn(true);
        when(page.version()).thenReturn("v1");
        var response = (Response) awaitOnContext(() -> {
            context.putLocal("inertia-request", true);
            context.putLocal("request-method", "POST");
            context.removeLocal("inertia-version");
            return processor.process(page);
        });
        assertThat(response.getStatus()).isEqualTo(200);
    }
}
