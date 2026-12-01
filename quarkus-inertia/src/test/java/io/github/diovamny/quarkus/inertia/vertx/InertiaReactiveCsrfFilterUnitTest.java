package io.github.diovamny.quarkus.inertia.vertx;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.quarkus.inertia.api.Inertia;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.security.InertiaCsrfService;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.ext.web.RoutingContext;
import io.vertx.ext.web.Session;

/** Pure unit coverage for the reactive-route CSRF pre-handler. */
class InertiaReactiveCsrfFilterUnitTest {

    private InertiaReactiveCsrfFilter filter;
    private RoutingContext rc;
    private InertiaCsrfService csrfService;
    private InertiaConfig config;

    @BeforeEach
    void setUp() {
        filter = new InertiaReactiveCsrfFilter();
        csrfService = mock(InertiaCsrfService.class);
        config = mock(InertiaConfig.class);
        filter.csrfService = csrfService;
        filter.config = config;
        filter.responseWriter = mock(ReactiveResponseWriter.class);
        filter.inertia = mock(Inertia.class);

        rc = mock(RoutingContext.class);
        var response = mock(HttpServerResponse.class);
        lenient().when(rc.response()).thenReturn(response);
        lenient().when(response.ended()).thenReturn(false);
        lenient().when(response.closed()).thenReturn(false);
        var request = mock(HttpServerRequest.class);
        lenient().when(rc.request()).thenReturn(request);
        lenient().when(request.method()).thenReturn(HttpMethod.GET);
        lenient().when(request.path()).thenReturn("/api/users");
        lenient().when(rc.session()).thenReturn(mock(Session.class));
        lenient().when(config.securityReactiveCsrfPaths()).thenReturn(Optional.of(java.util.List.of()));
        lenient().when(csrfService.getOrCreateToken(rc)).thenReturn("token");
        lenient().when(csrfService.isStateChanging(anyString())).thenReturn(false);
    }

    @Test
    void disabledModePassesThrough() {
        when(config.securityMode()).thenReturn(Optional.of("disabled"));
        filter.filter(rc);
        verify(rc).next();
        verify(filter.responseWriter, never()).write(any(RoutingContext.class), any());
    }

    @Test
    void frameworkModeWithUndeclaredPathPassesThrough() {
        when(config.securityMode()).thenReturn(Optional.of("framework"));
        filter.filter(rc);
        verify(rc).next();
    }

    @Test
    void adapterModeWithHandledFlagPassesThrough() {
        when(config.securityMode()).thenReturn(Optional.of("adapter"));
        when(rc.get(InertiaCsrfService.CONTEXT_HANDLED)).thenReturn(Boolean.TRUE);
        filter.filter(rc);
        verify(rc).next();
    }

    @Test
    void adapterModeValidatesAndStoresToken() {
        when(config.securityMode()).thenReturn(Optional.of("adapter"));
        when(csrfService.isStateChanging("GET")).thenReturn(true);
        when(csrfService.matches(anyString(), any())).thenReturn(true);
        filter.filter(rc);
        verify(rc).put(InertiaCsrfService.CONTEXT_TOKEN, "token");
        verify(rc).next();
    }

    @Test
    void endedResponseIsIgnored() {
        when(rc.response().ended()).thenReturn(true);
        filter.filter(rc);
        verify(rc, never()).next();
    }
}
