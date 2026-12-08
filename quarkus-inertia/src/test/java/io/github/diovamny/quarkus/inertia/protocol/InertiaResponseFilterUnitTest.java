package io.github.diovamny.quarkus.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;

import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.vertx.core.Context;
import io.vertx.core.Vertx;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.MultivaluedHashMap;

class InertiaResponseFilterUnitTest {

    private Vertx vertx;

    @AfterEach
    void tearDown() {
        if (vertx != null) {
            vertx.close();
        }
    }

    @Test
    void shouldConvert302To303ForPut() {
        assertThat(InertiaResponseFilter.normalizeRedirectStatus("PUT", 302)).isEqualTo(303);
    }

    @Test
    void shouldConvert302To303ForPatch() {
        assertThat(InertiaResponseFilter.normalizeRedirectStatus("PATCH", 302)).isEqualTo(303);
    }

    @Test
    void shouldConvert302To303ForDelete() {
        assertThat(InertiaResponseFilter.normalizeRedirectStatus("DELETE", 302)).isEqualTo(303);
    }

    @Test
    void shouldConvert302To303ForQuery() {
        assertThat(InertiaResponseFilter.normalizeRedirectStatus("QUERY", 302)).isEqualTo(303);
    }

    @Test
    void shouldKeep303ForPut() {
        assertThat(InertiaResponseFilter.normalizeRedirectStatus("PUT", 303)).isEqualTo(303);
    }

    @Test
    void shouldKeep302ForGet() {
        assertThat(InertiaResponseFilter.normalizeRedirectStatus("GET", 302)).isEqualTo(302);
    }

    @Test
    void shouldConvert302To303ForPost() {
        assertThat(InertiaResponseFilter.normalizeRedirectStatus("POST", 302)).isEqualTo(303);
    }

    @Test
    void shouldKeep307ForPut() {
        assertThat(InertiaResponseFilter.normalizeRedirectStatus("PUT", 307)).isEqualTo(307);
    }

    @Test
    void shouldConvert301To303ForPut() {
        assertThat(InertiaResponseFilter.normalizeRedirectStatus("PUT", 301)).isEqualTo(303);
    }

    @Test
    void empty200NonGetWithRefererRestoresFlashAndRedirects() throws Exception {
        vertx = Vertx.vertx();
        var ctx = vertx.getOrCreateContext();
        InertiaContextLocals.put(ctx, "referer-url", "/users");
        InertiaContextLocals.put(ctx, "inertia-request", true);
        InertiaContextLocals.put(ctx, "inertia-flash-snapshot", Map.of("message", "Saved"));

        var filter = new InertiaResponseFilter();
        var configField = InertiaResponseFilter.class.getDeclaredField("config");
        configField.setAccessible(true);
        configField.set(filter, mock(InertiaConfig.class));

        var flashStoreField = InertiaResponseFilter.class.getDeclaredField("flashStore");
        flashStoreField.setAccessible(true);
        var flashStore = mock(FlashStore.class);
        flashStoreField.set(filter, flashStore);

        var response = mock(ContainerResponseContext.class);
        when(response.getStatus()).thenReturn(200);
        when(response.getEntity()).thenReturn(null);
        var headers = new MultivaluedHashMap<String, Object>();
        when(response.getHeaders()).thenReturn(headers);

        var method = InertiaResponseFilter.class.getDeclaredMethod(
            "handleEmptyResponse", ContainerResponseContext.class, Context.class);
        method.setAccessible(true);
        method.invoke(filter, response, ctx);

        assertThat(headers.getFirst("Location")).isEqualTo("/users");
        verify(flashStore).putAll(Map.of("message", "Saved"));
    }

    @Test
    void empty200WithoutRefererDoesNotRestoreFlash() throws Exception {
        vertx = Vertx.vertx();
        var ctx = vertx.getOrCreateContext();
        InertiaContextLocals.put(ctx, "inertia-request", true);
        InertiaContextLocals.put(ctx, "inertia-flash-snapshot", Map.of("message", "Saved"));

        var filter = new InertiaResponseFilter();
        var flashStoreField = InertiaResponseFilter.class.getDeclaredField("flashStore");
        flashStoreField.setAccessible(true);
        var flashStore = mock(FlashStore.class);
        flashStoreField.set(filter, flashStore);

        var response = mock(ContainerResponseContext.class);
        when(response.getStatus()).thenReturn(200);
        when(response.getEntity()).thenReturn(null);
        var headers = new MultivaluedHashMap<String, Object>();
        when(response.getHeaders()).thenReturn(headers);

        var method = InertiaResponseFilter.class.getDeclaredMethod(
            "handleEmptyResponse", ContainerResponseContext.class, Context.class);
        method.setAccessible(true);
        method.invoke(filter, response, ctx);

        verify(flashStore, never()).putAll(anyMap());
    }
}
