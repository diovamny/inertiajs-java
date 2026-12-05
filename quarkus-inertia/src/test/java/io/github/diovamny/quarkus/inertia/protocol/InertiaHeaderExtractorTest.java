package io.github.diovamny.quarkus.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import io.vertx.ext.web.RoutingContext;
import org.junit.jupiter.api.Test;

class InertiaHeaderExtractorTest {

    @Test
    void capturesSocketIdInRoutingContext() {
        Map<String, Object> values = new HashMap<>();
        RoutingContext rc = mock(RoutingContext.class);
        when(rc.get(anyString())).thenAnswer(inv -> values.get(inv.getArgument(0)));
        doAnswer(inv -> {
            values.put(inv.getArgument(0), inv.getArgument(1));
            return rc;
        }).when(rc).put(anyString(), org.mockito.ArgumentMatchers.any());

        var headers = Map.of(
            "X-Inertia", "true",
            "X-Socket-Id", "socket-7");
        new InertiaHeaderExtractor().extract(rc, null, "GET", "/users", headers::get);

        assertThat(values).containsEntry("inertia-socket-id", "socket-7");
    }

    @Test
    void capturesScrollMergeIntentInRoutingContext() {
        Map<String, Object> values = new HashMap<>();
        RoutingContext rc = mock(RoutingContext.class);
        when(rc.get(anyString())).thenAnswer(inv -> values.get(inv.getArgument(0)));
        doAnswer(inv -> {
            values.put(inv.getArgument(0), inv.getArgument(1));
            return rc;
        }).when(rc).put(anyString(), org.mockito.ArgumentMatchers.any());

        var headers = Map.of(
            "X-Inertia", "true",
            "X-Inertia-Infinite-Scroll-Merge-Intent", "prepend");
        new InertiaHeaderExtractor().extract(rc, null, "GET", "/users", headers::get);

        assertThat(values).containsEntry("inertia-scroll-merge-intent", "prepend");
    }
}
