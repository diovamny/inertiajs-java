package io.github.diovamny.quarkus.inertia.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;

import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.spi.ErrorMapper;

class ErrorResponseFactoryUnitTest {

    private ErrorResponseFactory factory(int errorStatus, String errorComponent, String version,
            boolean errorDetailsEnabled) {
        var factory = new ErrorResponseFactory();
        factory.config = new InertiaConfig() {
            @Override public String rootTemplate() { return "index.html"; }
            @Override public boolean ssrEnabled() { return false; }
            @Override public String ssrUrl() { return "http://localhost:13714"; }
            @Override public boolean ssrRemoteEnabled() { return false; }
            @Override public java.util.Optional<java.util.List<String>> ssrAllowedHosts() { return java.util.Optional.empty(); }
            @Override public java.time.Duration ssrConnectTimeout() { return java.time.Duration.ofSeconds(5); }
            @Override public java.time.Duration ssrReadTimeout() { return java.time.Duration.ofSeconds(10); }
            @Override public int ssrBreakerFailureThreshold() { return 5; }
            @Override public java.time.Duration ssrBreakerCooldown() { return java.time.Duration.ofSeconds(30); }
            @Override public boolean ssrCacheEnabled() { return false; }
            @Override public java.time.Duration ssrCacheTtl() { return java.time.Duration.ofMinutes(15); }
            @Override public boolean ssrSupervisorEnabled() { return false; }
            @Override public String ssrSupervisorCommand() { return "node"; }
            @Override public String ssrSupervisorEntry() { return "dist-ssr/ssr.mjs"; }
            @Override public java.util.Optional<String> ssrSupervisorWorkdir() { return java.util.Optional.empty(); }
            @Override public int ssrSupervisorMaxRestarts() { return 5; }
            @Override public String versionStrategy() { return "custom"; }
            @Override public java.util.Optional<String> versionCustom() { return java.util.Optional.of(version); }
            @Override public boolean versionRequireClientHeader() { return false; }
            @Override public boolean encryptHistory() { return false; }
            @Override public boolean clearHistory() { return false; }
            @Override public String csrfRefreshPolicy() { return "always"; }
            @Override public boolean serverHead() { return false; }
            @Override public String metaTitleTemplate() { return "%s"; }
            @Override public boolean camelizeProps() { return false; }
            @Override public boolean flashMirrorProps() { return false; }
            @Override public java.util.Optional<String> serverOrigin() { return java.util.Optional.empty(); }
            @Override public java.util.Optional<Boolean> csrfEnabled() { return java.util.Optional.empty(); }
            @Override public java.util.Optional<String> rootView() { return java.util.Optional.empty(); }
            @Override public java.util.Optional<java.util.List<String>> flashKeys() { return java.util.Optional.empty(); }
            @Override public boolean alwaysIncludeErrors() { return true; }
            @Override public boolean validationAllErrors() { return false; }
            @Override public int errorStatus() { return errorStatus; }
            @Override public String errorComponent() { return errorComponent; }
            @Override public boolean lazyEtagEnabled() { return true; }
            @Override public long maxPageBytes() { return 33554432L; }
            @Override public long pageSizeWarningBytes() { return 2097152L; }
            @Override public java.util.Optional<java.util.List<String>> ssrExcludePaths() { return java.util.Optional.empty(); }
            @Override public boolean useQute() { return false; }
            @Override public boolean errorDetailsEnabled() { return errorDetailsEnabled; }
            @Override public boolean templateCacheEnabled() { return true; }
            @Override public boolean conventionRoutingEnabled() { return false; }
            @Override public java.util.Optional<String> conventionRoutingPrefix() { return java.util.Optional.empty(); }
            @Override public java.util.Optional<String> securityMode() { return java.util.Optional.empty(); }
            @Override public boolean securityFailOnFallback() { return false; }
            @Override public boolean securityAllowDisabledInProduction() { return false; }
            @Override public String securityLoginUrl() { return "/login"; }
            @Override public String securityForbiddenComponent() { return "Errors/Forbidden"; }
            @Override public String securityCsrfFailurePath() { return "/"; }
            @Override public String securityNonInertiaCsrfAction() { return "pass-through"; }
            @Override public String securityCsrfFlashKey() { return "error"; }
            @Override public String securityCsrfFlashMessage() { return "La página expiró. Vuelve a intentarlo."; }
            @Override public String securityCookieSameSite() { return "Lax"; }
            @Override public boolean securityCookieSecure() { return false; }
            @Override public String securityCookiePath() { return "/"; }
            @Override public java.util.Optional<String> securityCookieDomain() { return java.util.Optional.empty(); }
            @Override public java.util.Optional<java.util.List<String>> securityReactiveCsrfPaths() { return java.util.Optional.empty(); }
            @Override public boolean authPropsEnabled() { return false; }
            @Override public boolean bigintEnabled() { return false; }
            @Override public boolean sessionEnabled() { return true; }
            @Override public String jpaGuardrailMode() { return "warn"; }
            @Override public String jpaGuardrailDepth() { return "shallow"; }
            @Override public int jpaGuardrailMaxDepth() { return 5; }
            @Override public int jpaGuardrailCollectionSampleLimit() { return 5; }
        };
        factory.versionProvider = () -> version;
        return factory;
    }

    @Test
    void returnsErrorPageWithConfiguredStatusWithoutMapper() {
        var factory = factory(500, "ErrorPage", "v1.0.0", true);
        var response = factory.handle(new RuntimeException("boom"));

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getHeaderString("X-Inertia")).isEqualTo("true");
        assertThat(response.getMediaType()).isEqualTo(MediaType.APPLICATION_JSON_TYPE);
        var entity = (Map<String, Object>) response.getEntity();
        assertThat(entity).containsEntry("component", "ErrorPage");
        assertThat(entity).containsEntry("version", "v1.0.0");
        var props = (Map<String, Object>) entity.get("props");
        assertThat(props).containsEntry("message", "boom");
        assertThat(props).containsEntry("status", 500);
    }

    @Test
    void usesExplicitStatusForWebApplicationExceptions() {
        var factory = factory(500, "ErrorPage", "v1.0.0", true);
        var response = factory.handle(new IllegalStateException("forbidden"), 403);

        assertThat(response.getStatus()).isEqualTo(403);
        var entity = (Map<String, Object>) response.getEntity();
        var props = (Map<String, Object>) entity.get("props");
        assertThat(props).containsEntry("status", 403);
    }

    @Test
    void usesRegisteredMapperWhenResolvable() {
        var mapper = (ErrorMapper) error -> Response.status(500).entity("custom").build();
        var base = factory(500, "ErrorPage", "v1.0.0", true);
        ErrorResponseFactory factory = new ErrorResponseFactory() {
            @Override
            public ErrorMapper resolveMapper() {
                return mapper;
            }
        };
        factory.config = base.config;
        factory.versionProvider = base.versionProvider;

        var response = factory.handle(new RuntimeException());

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getEntity()).isEqualTo("custom");
    }

    @Test
    void mapsBusinessExceptionsToSemanticStatuses() {
        var factory = factory(500, "ErrorPage", "v1.0.0", true);

        assertThat(factory.statusFor(new IllegalArgumentException("bad")))
            .isEqualTo(400);
        assertThat(factory.statusFor(new SecurityException("denied")))
            .isEqualTo(403);
        assertThat(factory.statusFor(new IllegalStateException("state")))
            .isEqualTo(409);
        assertThat(factory.statusFor(new jakarta.validation.ValidationException("rule")))
            .isEqualTo(422);
    }

    @Test
    void mapsCauseWhenWrapped() {
        var factory = factory(500, "ErrorPage", "v1.0.0", true);

        assertThat(factory.statusFor(new RuntimeException(new IllegalArgumentException("bad"))))
            .isEqualTo(400);
    }

    @Test
    void fallsBackToConfiguredStatusForUnknownExceptions() {
        var factory = factory(500, "ErrorPage", "v1.0.0", true);

        assertThat(factory.statusFor(new RuntimeException("boom"))).isEqualTo(500);
        assertThat(factory.statusFor(null)).isEqualTo(500);
        assertThat(factory.statusFor(new jakarta.validation.ConstraintViolationException("cve", Set.of())))
            .isEqualTo(500);
    }

    @Test
    void errorDetailsAreHiddenByDefault() {
        var factory = factory(500, "ErrorPage", "v1.0.0", false);

        var response = factory.handle(new RuntimeException("boom"));

        var entity = (Map<String, Object>) response.getEntity();
        var props = (Map<String, Object>) entity.get("props");
        assertThat(props).containsEntry("message", "Internal Server Error");
        assertThat(props).doesNotContainValue("boom");
    }
}
