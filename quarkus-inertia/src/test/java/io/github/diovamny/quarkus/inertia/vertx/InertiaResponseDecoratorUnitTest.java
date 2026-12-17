package io.github.diovamny.quarkus.inertia.vertx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals;
import io.github.diovamny.quarkus.inertia.security.InertiaCsrfService;
import io.vertx.core.Context;
import io.vertx.core.Vertx;
import io.vertx.ext.web.RoutingContext;
import jakarta.ws.rs.core.Response;

/** Pure unit coverage for the reactive response decorator (PIT-visible). */
class InertiaResponseDecoratorUnitTest {

    private Vertx vertx;
    private Context ctx;
    private InertiaResponseDecorator decorator;

    @BeforeEach
    void setUp() {
        vertx = Vertx.vertx();
        ctx = vertx.getOrCreateContext();
        decorator = new InertiaResponseDecorator();
        decorator.config = mock(InertiaConfig.class);
        decorator.csrfService = mock(InertiaCsrfService.class);
    }

    @AfterEach
    void tearDown() {
        vertx.close();
    }

    private void onContext(Consumer<Context> body) {
        var done = new CompletableFuture<Void>();
        ctx.runOnContext(v -> {
            try {
                body.accept(ctx);
                done.complete(null);
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        done.join();
    }

    @Test
    void withoutVertxContextReturnsResponseUnchanged() {
        var result = decorator.decorate(mock(RoutingContext.class), Response.ok("body").build());
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.entity()).isEqualTo("body");
    }

    @Test
    void inertiaVisitAddsVaryHeader() {
        onContext(c -> {
            InertiaContextLocals.put(c, "inertia-request", Boolean.TRUE);
            var result = decorator.decorate(mock(RoutingContext.class),
                Response.ok("{\"component\":\"Users\"}").build());
            assertThat(result.status()).isEqualTo(200);
            assertThat(result.headers().get("Vary")).contains("X-Inertia");
        });
    }

    @Test
    void customHeadersAreApplied() {
        onContext(c -> {
            InertiaContextLocals.put(c, "inertia-request", Boolean.TRUE);
            InertiaContextLocals.put(c, "inertia-response-headers", Map.of("X-Test", "value"));
            var result = decorator.decorate(mock(RoutingContext.class), Response.ok("body").build());
            assertThat(result.headers().get("X-Test")).isEqualTo("value");
        });
    }

    @Test
    void precognitionSuccessBecomesNoContent() {
        onContext(c -> {
            InertiaContextLocals.put(c, "inertia-precognition", Boolean.TRUE);
            var result = decorator.decorate(mock(RoutingContext.class), Response.ok("body").build());
            assertThat(result.status()).isEqualTo(204);
            assertThat(result.headers().get("Precognition-Success")).isEqualTo("true");
        });
    }

    @Test
    void redirectForInertiaVisitIsNormalized() {
        onContext(c -> {
            InertiaContextLocals.put(c, "inertia-request", Boolean.TRUE);
            var result = decorator.decorate(mock(RoutingContext.class),
                Response.status(302).header("Location", "/users").build());
            assertThat(result.status()).isIn(302, 303);
        });
    }

    @Test
    void empty200WithRefererRestoresFlashAndRedirects() {
        onContext(c -> {
            InertiaContextLocals.put(c, "inertia-request", Boolean.TRUE);
            InertiaContextLocals.put(c, "referer-url", "http://localhost/users");
            InertiaContextLocals.put(c, "inertia-flash-snapshot", Map.of("message", "Saved"));
            InertiaContextLocals.put(c, "request-method", "POST");   // used by handleRedirect
            var flashStore = mock(FlashStore.class);
            decorator.flashStore = flashStore;

            var request = mock(io.vertx.core.http.HttpServerRequest.class);
            when(request.absoluteURI()).thenReturn("http://localhost/dashboard");
            when(request.method()).thenReturn(io.vertx.core.http.HttpMethod.POST);
            when(request.scheme()).thenReturn("http");
            when(request.authority()).thenReturn(io.vertx.core.net.HostAndPort.create("localhost", 80));
            var rc = mock(RoutingContext.class);
            when(rc.request()).thenReturn(request);

            var result = decorator.decorate(rc, Response.ok().build());
            // P1-4 filter order: empty-200 conversion first, then 302 -> 303.
            assertThat(result.status()).isEqualTo(303);
            assertThat(result.headers().get("Location")).contains("/users");
            // H03: a snapshot drained for a bodyless response is restored (not
            // re-written) so flash written afterwards is never clobbered.
            verify(flashStore).restore(Map.of("message", "Saved"));
        });
    }

    @Test
    void empty200WithoutRefererFallsBackToContextRootAndRestoresFlash() {
        onContext(c -> {
            InertiaContextLocals.put(c, "inertia-request", Boolean.TRUE);
            InertiaContextLocals.put(c, "inertia-flash-snapshot", Map.of("message", "Saved"));
            InertiaContextLocals.put(c, "request-method", "POST");
            var flashStore = mock(FlashStore.class);
            decorator.flashStore = flashStore;

            var request = mock(io.vertx.core.http.HttpServerRequest.class);
            when(request.absoluteURI()).thenReturn("http://localhost/dashboard");
            when(request.method()).thenReturn(io.vertx.core.http.HttpMethod.POST);
            var rc = mock(RoutingContext.class);
            when(rc.request()).thenReturn(request);

            var result = decorator.decorate(rc, Response.ok().build());
            assertThat(result.status()).isEqualTo(303);
            assertThat(result.headers().get("Location")).isEqualTo("/");
            // H03: read, consume and restore are separated operations now.
            verify(flashStore).restore(Map.of("message", "Saved"));
        });
    }
}
