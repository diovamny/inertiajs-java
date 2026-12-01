package io.github.diovamny.quarkus.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.inject.Instance;

/** Pure unit coverage for convention-based component resolution. */
class ConventionComponentResolverUnitTest {

    private ConventionComponentResolver resolver;
    private RoutingContext routingContext;
    private HttpServerRequest request;

    @BeforeEach
    void setUp() throws Exception {
        var config = mock(InertiaConfig.class);
        when(config.conventionRoutingPrefix()).thenReturn(Optional.empty());
        routingContext = mock(RoutingContext.class);
        request = mock(HttpServerRequest.class);
        when(routingContext.request()).thenReturn(request);

        @SuppressWarnings("unchecked")
        var instance = (Instance<RoutingContext>) mock(Instance.class);
        when(instance.isResolvable()).thenReturn(true);
        when(instance.get()).thenReturn(routingContext);

        resolver = new ConventionComponentResolver();
        set("config", config);
        set("routingContextInstance", instance);
    }

    private void set(String name, Object value) throws Exception {
        var field = ConventionComponentResolver.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(resolver, value);
    }

    @Test
    void explicitComponentIsKept() {
        assertThat(resolver.transform("Users/Edit")).isEqualTo("Users/Edit");
    }

    @Test
    void pathResolvesByConvention() {
        when(request.path()).thenReturn("/users/edit/42");
        assertThat(resolver.transform(null)).isEqualTo("Users/Edit");
        assertThat(resolver.transform("")).isEqualTo("Users/Edit");
    }

    @Test
    void slugAndRootPathsResolveToIndex() {
        when(request.path()).thenReturn("/");
        assertThat(resolver.transform(null)).isEqualTo("Index");
        when(request.path()).thenReturn("/123e4567-e89b-12d3-a456-426614174000/users");
        assertThat(resolver.transform(null)).isEqualTo("Users");
        when(request.path()).thenReturn(null);
        assertThat(resolver.transform(null)).isEqualTo("Index");
    }

    @Test
    void prefixIsAppliedWhenConfigured() throws Exception {
        var config = mock(InertiaConfig.class);
        when(config.conventionRoutingPrefix()).thenReturn(Optional.of("Frontend/"));
        set("config", config);
        assertThat(resolver.transform("Users/Index")).isEqualTo("Frontend/Users/Index");
    }
}
