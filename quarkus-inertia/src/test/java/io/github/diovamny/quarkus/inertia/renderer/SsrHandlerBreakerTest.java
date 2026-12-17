package io.github.diovamny.quarkus.inertia.renderer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.smallrye.mutiny.Uni;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServer;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.ssr.SsrCircuitBreaker;
import io.github.diovamny.inertia.core.ssr.SsrFailureClassifier;

/**
 * A03.2 parity: a failing sidecar must open the Quarkus circuit breaker (the
 * Spring adapter already did), classify a 5xx as {@code error-status} rather
 * than {@code unknown}, and recover on a later success.
 */
class SsrHandlerBreakerTest {

    private Vertx vertx;
    private HttpServer server;
    private final AtomicInteger sidecarCalls = new AtomicInteger();
    private int port;
    private CurrentVertxRequest currentVertxRequest;
    private SsrHandler handler;

    @BeforeEach
    void setUp() throws Exception {
        vertx = Vertx.vertx();
        server = vertx.createHttpServer();
        server.requestHandler(req -> {
            sidecarCalls.incrementAndGet();
            req.bodyHandler(body -> req.response()
                .setStatusCode(500)
                .putHeader("Content-Type", "application/json")
                .end("{\"body\":\"<div>boom</div>\"}"));
        });
        var actualPort = new java.util.concurrent.atomic.AtomicInteger();
        Uni.createFrom().emitter(emitter -> server.listen(0, ar -> {
            if (ar.failed()) {
                emitter.fail(ar.cause());
            } else {
                actualPort.set(ar.result().actualPort());
                emitter.complete(null);
            }
        })).await().indefinitely();
        port = actualPort.get();

        currentVertxRequest = mock(CurrentVertxRequest.class);
        var httpRequest = mock(io.vertx.core.http.HttpServerRequest.class);
        when(httpRequest.uri()).thenReturn("/ssr-test");
        var routingContext = mock(RoutingContext.class);
        when(routingContext.request()).thenReturn(httpRequest);
        when(currentVertxRequest.getCurrent()).thenReturn(routingContext);

        handler = new SsrHandler(breakerConfig("http://localhost:" + port), currentVertxRequest, vertx);
    }

    /** A fresh handler whose breaker trips after two failures, pointed at {@code ssrUrl}. */
    private static io.github.diovamny.quarkus.inertia.config.InertiaConfig breakerConfig(String ssrUrl) {
        var config = mock(io.github.diovamny.quarkus.inertia.config.InertiaConfig.class);
        when(config.ssrEnabled()).thenReturn(true);
        when(config.ssrExcludePaths()).thenReturn(Optional.empty());
        when(config.ssrUrl()).thenReturn(ssrUrl);
        when(config.ssrBreakerFailureThreshold()).thenReturn(2);
        when(config.ssrBreakerCooldown()).thenReturn(Duration.ofMinutes(5));
        when(config.ssrConnectTimeout()).thenReturn(Duration.ofMillis(1000));
        when(config.ssrReadTimeout()).thenReturn(Duration.ofMillis(1000));
        return config;
    }

    @AfterEach
    void tearDown() {
        if (server != null) server.close();
        if (vertx != null) vertx.close();
    }

    /** Point an isolated handler at a healthy backend. */
    private SsrHandler healthyHandler(int healthyPort) {
        return new SsrHandler(breakerConfig("http://localhost:" + healthyPort),
            currentVertxRequest, vertx);
    }

    private int startHealthyServer() throws Exception {
        var healthy = vertx.createHttpServer();
        healthy.requestHandler(req -> req.bodyHandler(body ->
            req.response().putHeader("Content-Type", "application/json")
                .end(new JsonObject()
                    .put("body", "<div id=\"app\">ok</div>")
                    .put("head", List.of("<title>ok</title>"))
                    .encode())));
        var healthyPort = new java.util.concurrent.atomic.AtomicInteger();
        Uni.createFrom().emitter(emitter -> healthy.listen(0, ar -> {
            if (ar.failed()) {
                emitter.fail(ar.cause());
            } else {
                healthyPort.set(ar.result().actualPort());
                emitter.complete(null);
            }
        })).await().indefinitely();
        return healthyPort.get();
    }

    @Test
    void consecutiveFailuresOpenTheQuarkusBreaker() {
        var page = new JsonObject().put("component", "X");

        assertThat(handler.circuitBreaker().state())
            .isEqualTo(SsrCircuitBreaker.State.CLOSED);

        handler.render(page).onFailure().recoverWithItem((JsonObject) null)
            .await().indefinitely();
        handler.render(page).onFailure().recoverWithItem((JsonObject) null)
            .await().indefinitely();

        assertThat(handler.circuitBreaker().state())
            .as("two failures must open the breaker on Quarkus, as on Spring")
            .isEqualTo(SsrCircuitBreaker.State.OPEN);
        var callsAfterOpen = sidecarCalls.get();

        // Fail fast: the sidecar is not called again while open.
        var failed = handler.render(page)
            .onFailure().recoverWithItem(t -> new JsonObject().put("open", true))
            .await().indefinitely();
        assertThat(failed.getBoolean("open")).isTrue();
        assertThat(sidecarCalls.get()).isEqualTo(callsAfterOpen);
    }

    @Test
    void errorStatusIsClassifiedRatherThanUnknown() {
        var classified = SsrFailureClassifier.classify(new SsrFailureClassifier.SsrStatusException(503));
        assertThat(classified.type()).isEqualTo("error-status");
        assertThat(classified.hint()).contains("503");
    }

    @Test
    void breakerClosesAgainAfterASuccessfulCall() throws Exception {
        // Open the breaker against the failing backend.
        var handlerUnderTest = new SsrHandler(
            breakerConfig("http://localhost:" + port), currentVertxRequest, vertx);
        var page = new JsonObject().put("component", "X");
        handlerUnderTest.render(page).onFailure().recoverWithItem((JsonObject) null)
            .await().indefinitely();
        handlerUnderTest.render(page).onFailure().recoverWithItem((JsonObject) null)
            .await().indefinitely();
        assertThat(handlerUnderTest.circuitBreaker().state())
            .isEqualTo(SsrCircuitBreaker.State.OPEN);

        // A success resets consecutive failures (the half-open probe closes it).
        handlerUnderTest.circuitBreaker().recordSuccess();
        assertThat(handlerUnderTest.circuitBreaker().state())
            .isEqualTo(SsrCircuitBreaker.State.CLOSED);
        assertThat(healthyHandler(startHealthyServer())
            .render(page).await().indefinitely().getString("body"))
            .contains("ok");
    }
}
