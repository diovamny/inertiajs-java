package io.github.diovamny.quarkus.inertia.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.vertx.ext.web.RoutingContext;
import io.vertx.ext.web.Session;
import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;

/** Pure unit coverage for the JAX-RS CSRF filter (PIT-visible). */
class InertiaCsrfFilterUnitTest {

    private InertiaCsrfFilter filter;
    private InertiaCsrfService csrfService;
    private ContainerRequestContext request;
    private ContainerResponseContext response;
    private MultivaluedMap<String, String> headers;
    private Session session;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        csrfService = mock(InertiaCsrfService.class);
        when(csrfService.enabled()).thenReturn(true);
        lenient().when(csrfService.isStateChanging(anyString())).thenReturn(true);
        lenient().when(csrfService.isLazyRefresh()).thenReturn(true);
        lenient().when(csrfService.getOrCreateToken(any())).thenReturn("abc");
        lenient().when(csrfService.cookieHeader("abc")).thenReturn("XSRF-TOKEN=abc");
        lenient().when(csrfService.matches(eq("abc"), anyString())).thenReturn(true);

        session = mock(Session.class);
        when(session.get(InertiaCsrfService.SESSION_ATTR)).thenReturn("abc");
        var rc = mock(RoutingContext.class);
        when(rc.session()).thenReturn(session);
        var httpRequest = mock(io.vertx.core.http.HttpServerRequest.class);
        lenient().when(rc.request()).thenReturn(httpRequest);
        lenient().when(httpRequest.getHeader(anyString())).thenReturn(null);
        lenient().when(httpRequest.scheme()).thenReturn("http");
        lenient().when(httpRequest.authority()).thenReturn(io.vertx.core.net.HostAndPort.authority("localhost", 80));
        var instance = (Instance<RoutingContext>) mock(Instance.class);
        when(instance.get()).thenReturn(rc);

        var config = mock(InertiaConfig.class);
        lenient().when(config.securityCsrfFailurePath()).thenReturn("/");
        lenient().when(config.securityCsrfFlashKey()).thenReturn("error");
        lenient().when(config.securityCsrfFlashMessage()).thenReturn("expired");

        filter = new InertiaCsrfFilter();
        filter.routingContext = instance;
        filter.config = config;
        filter.csrfService = csrfService;
        filter.flashStore = mock(FlashStore.class);

        request = mock(ContainerRequestContext.class);
        headers = mock(MultivaluedMap.class);
        when(request.getHeaders()).thenReturn(headers);
        when(request.getCookies()).thenReturn(new HashMap<>());
        when(request.getHeaderString("X-Inertia")).thenReturn("true");
        when(request.getHeaderString("X-XSRF-TOKEN")).thenReturn("abc");
        when(request.getMethod()).thenReturn("POST");

        response = mock(ContainerResponseContext.class);
        @SuppressWarnings("unchecked")
        MultivaluedMap<String, Object> responseHeaders = mock(MultivaluedMap.class);
        when(response.getHeaders()).thenReturn(responseHeaders);
    }

    @Test
    void validTokenPassesThrough() {
        filter.filter(request);
        verify(request, never()).abortWith(any(Response.class));
        verify(headers).putSingle("X-CSRF-TOKEN", "abc");
    }

    @Test
    void invalidTokenAbortsWithSeeOther() {
        when(csrfService.matches(eq("abc"), anyString())).thenReturn(false);
        filter.filter(request);
        var captor = org.mockito.ArgumentCaptor.forClass(Response.class);
        verify(request).abortWith(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(303);
    }

    @Test
    void nonInertiaRequestIsIgnored() {
        when(request.getHeaderString("X-Inertia")).thenReturn(null);
        filter.filter(request);
        verify(request, never()).abortWith(any(Response.class));
    }

    @Test
    void responseIssuesCsrfCookie() {
        filter.filter(request, response);
        verify(response.getHeaders()).add(eq("Set-Cookie"), eq("XSRF-TOKEN=abc"));
    }
}
