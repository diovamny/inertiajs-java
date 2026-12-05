package io.github.diovamny.quarkus.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.spi.FlashStore;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.ws.rs.core.Response;

/** Pure unit coverage for redirect normalization (PIT-visible). */
class RedirectProcessorUnitTest {

    private CurrentVertxRequest current;
    private RoutingContext rc;
    private HttpServerRequest request;
    private RedirectProcessor processor;

    @BeforeEach
    void setUp() {
        current = mock(CurrentVertxRequest.class);
        rc = mock(RoutingContext.class);
        request = mock(HttpServerRequest.class);
        when(current.getCurrent()).thenReturn(rc);
        lenient().when(rc.request()).thenReturn(request);
        lenient().when(request.method()).thenReturn(HttpMethod.GET);
        lenient().when(request.getHeader(any(String.class))).thenReturn(null);
        lenient().when(request.absoluteURI()).thenReturn("http://localhost/users");
        var flashStore = mock(FlashStore.class);
        lenient().when(flashStore.drain()).thenReturn(Map.of());
        processor = new RedirectProcessor(current, flashStore);
    }

    @Test
    void redirectsReactiveAndSync() {
        assertThat(processor.process("/users")).isNotNull();
        assertThat(processor.process("/users", true)).isNotNull();
        assertThat(processor.process("/users", Map.of("X-Test", "v"))).isNotNull();
        assertThat(processor.external("https://example.com")).isNotNull();
        assertThat(processor.back()).isNotNull();
        assertThat(processor.back("/users")).isNotNull();
        assertThat(processor.back(303, "/users")).isNotNull();
        assertThat(processor.back(303, Map.of("X-Test", "v"))).isNotNull();
        assertThat(processor.back(303, Map.of(), "/users")).isNotNull();

        assertThat(processor.processSync("/users").getStatus()).isEqualTo(302);
        assertThat(processor.processSync("/users", true).getStatus()).isEqualTo(302);
        assertThat(processor.processSync("/users", Map.of("X-Test", "v"))).isNotNull();
        assertThat(processor.externalSync("https://example.com")).isNotNull();
        assertThat(processor.backSync()).isNotNull();
        assertThat(processor.backSync("/users")).isNotNull();
        assertThat(processor.backSync(303, "/users")).isNotNull();
        assertThat(processor.backSync(303, Map.of("X-Test", "v"))).isNotNull();
        assertThat(processor.backSync(303, Map.of(), "/users")).isNotNull();
    }

    @Test
    void nonGetRedirectUsesSeeOther() {
        when(request.method()).thenReturn(HttpMethod.POST);
        assertThat(processor.processSync("/users").getStatus()).isEqualTo(303);
        when(request.method()).thenReturn(HttpMethod.PUT);
        assertThat(processor.processSync("/users").getStatus()).isEqualTo(303);
    }

    @Test
    void locationSameOriginOnInertiaIs409() {
        when(request.getHeader("X-Inertia")).thenReturn("true");

        Response response = processor.locationSync("/users");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeaderString("X-Inertia-Location")).isEqualTo("/users");
    }

    @Test
    void locationOnPlainVisitIs302WithLocation() {
        Response response = processor.locationSync("/users");

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeaderString("Location")).isEqualTo("/users");
    }

    @Test
    void precognitionValidateOnlyReturnsNoContent() {
        lenient().when(request.getHeader("Precognition")).thenReturn("true");
        when(request.getHeader("Precognition-Validate-Only")).thenReturn("true");
        Response response = processor.processSync("/users");
        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(response.getHeaderString("Precognition-Success")).isEqualTo("true");
    }
}
