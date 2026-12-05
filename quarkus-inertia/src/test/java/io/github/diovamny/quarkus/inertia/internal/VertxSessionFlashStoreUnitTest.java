package io.github.diovamny.quarkus.inertia.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.vertx.ext.web.RoutingContext;
import io.vertx.ext.web.Session;
import jakarta.enterprise.inject.Instance;

/** Pure unit coverage for the session-backed flash store (PIT-visible). */
class VertxSessionFlashStoreUnitTest {

    private Map<String, Object> data;
    private VertxSessionFlashStore store;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        data = new HashMap<>();
        var session = mock(Session.class);
        lenient().when(session.get(VertxSessionFlashStore.SESSION_KEY)).thenAnswer(inv -> data.isEmpty() ? null : data);
        lenient().when(session.get(any(String.class))).thenAnswer(inv -> data.get(inv.getArgument(0)));
        org.mockito.Mockito.doAnswer(inv -> {
            data.put(inv.getArgument(0), inv.getArgument(1));
            return session;
        }).when(session).put(any(String.class), any());
        org.mockito.Mockito.doAnswer(inv -> {
            data.remove(inv.getArgument(0));
            return session;
        }).when(session).remove(any(String.class));

        var rc = mock(RoutingContext.class);
        when(rc.session()).thenReturn(session);
        var instance = (Instance<RoutingContext>) mock(Instance.class);
        when(instance.isUnsatisfied()).thenReturn(false);
        when(instance.get()).thenReturn(rc);

        store = new VertxSessionFlashStore();
        store.routingContext = instance;
    }

    @Test
    void storesReadsPullsAndDrainsFlashData() {
        store.put("notice", "hello");
        assertThat(store.hasData()).isTrue();
        assertThat(store.get("notice", "default")).isEqualTo("hello");
        assertThat(store.pull("notice", "default")).isEqualTo("hello");
        assertThat(store.hasData()).isFalse();
        store.putAll(Map.of("a", 1, "b", 2));
        assertThat(store.drain()).containsEntry("a", 1).containsEntry("b", 2);
        assertThat(store.drain()).isEmpty();
    }

    @Test
    void nullAndEmptyInputsAreNoOps() {
        store.putAll(null);
        store.putAll(Map.of());
        assertThat(store.get("missing", "default")).isEqualTo("default");
        assertThat(store.pull("missing", "default")).isEqualTo("default");
        assertThat(store.hasData()).isFalse();
    }
}
