package io.github.diovamny.quarkus.inertia.vertx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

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
            InertiaContextLocals.put(c, "referer-url", "/users");
            InertiaContextLocals.put(c, "inertia-flash-snapshot", Map.of("message", "Saved"));
            var flashStore = mock(FlashStore.class);
            decorator.flashStore = flashStore;
            var result = decorator.decorate(mock(RoutingContext.class), Response.ok().build());
            assertThat(result.status()).isEqualTo(302);
            assertThat(result.headers().get("Location")).contains("/users");
            verify(flashStore).putAll(Map.of("message", "Saved"));
        });
    }

    @Test
    void empty200WithoutRefererDoesNotRestoreFlash() {
        onContext(c -> {
            InertiaContextLocals.put(c, "inertia-request", Boolean.TRUE);
            var flashStore = mock(FlashStore.class);
            decorator.flashStore = flashStore;
            var result = decorator.decorate(mock(RoutingContext.class), Response.ok().build());
            assertThat(result.status()).isEqualTo(200);
            verify(flashStore, never()).putAll(anyMap());
        });
    }
}
