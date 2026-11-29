package io.github.diovamny.quarkus.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Map;

import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.guardrail.JpaEntityGuardrail;
import io.github.diovamny.inertia.core.guardrail.JpaEntityGuardrail.Mode;
import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.version.VersionProvider;

class JpaGuardrailBuilderUnitTest {

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface Entity {
    }

    @Entity
    static class RawEntity {
    }

    private PageObjectBuilder builder;

    @BeforeEach
    void setUp() {
        var versionProvider = mock(VersionProvider.class);
        when(versionProvider.getVersion()).thenReturn("1.0.0");
        var flashStore = mock(FlashStore.class);
        when(flashStore.hasData()).thenReturn(false);
        var config = mock(InertiaConfig.class);
        when(config.camelizeProps()).thenReturn(false);
        var routingContext = mock(RoutingContext.class);
        var httpRequest = mock(HttpServerRequest.class);
        when(routingContext.request()).thenReturn(httpRequest);
        when(httpRequest.uri()).thenReturn("/users");
        var currentVertxRequest = mock(CurrentVertxRequest.class);
        when(currentVertxRequest.getCurrent()).thenReturn(routingContext);

        builder = new PageObjectBuilder(
            new SharedDataRegistry(), versionProvider, new PartialReloadProcessor(),
            new OncePropRegistry(), new MergePropProcessor(), flashStore,
            currentVertxRequest, config);
    }

    @Test
    void warnModeRendersNormally() {
        builder.setPropGuardrail(new JpaEntityGuardrail(Mode.WARN, true));

        var page = builder.build("Users/Index", Map.of("users", new RawEntity()), false)
            .await().indefinitely();

        assertThat(page.props()).containsKey("users");
    }

    @Test
    void errorModeBlocksTheRender() {
        builder.setPropGuardrail(new JpaEntityGuardrail(Mode.ERROR, true));

        assertThatThrownBy(() -> builder.build("Users/Index", Map.of("users", new RawEntity()), false)
                .await().indefinitely())
            .isInstanceOf(InertiaJpaSerializationException.class)
            .hasMessageContaining("INERTIA-JPA-001");
    }

    @Test
    void disabledModeIgnoresTheEntity() {
        builder.setPropGuardrail(new JpaEntityGuardrail(Mode.DISABLED, true));

        var page = builder.build("Users/Index", Map.of("users", new RawEntity()), false)
            .await().indefinitely();

        assertThat(page.props()).containsKey("users");
    }
}
