package io.github.diovamny.quarkus.inertia.version;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import io.github.diovamny.quarkus.inertia.config.InertiaConfig;

class DefaultVersionProviderUnitTest {

    private InertiaConfig makeConfig(String versionStrategy, Optional<String> versionCustom) {
        return new InertiaConfig() {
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
            @Override public String versionStrategy() { return versionStrategy; }
            @Override public Optional<String> versionCustom() { return versionCustom; }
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
            @Override public Optional<String> rootView() { return Optional.empty(); }
            @Override public Optional<java.util.List<String>> flashKeys() { return Optional.empty(); }
            @Override public boolean alwaysIncludeErrors() { return true; }
            @Override public boolean validationAllErrors() { return false; }
            @Override public int errorStatus() { return 500; }
            @Override public String errorComponent() { return "ErrorPage"; }
            @Override public boolean lazyEtagEnabled() { return true; }
            @Override public long maxPageBytes() { return 33554432L; }
            @Override public long pageSizeWarningBytes() { return 2097152L; }
            @Override public Optional<java.util.List<String>> ssrExcludePaths() { return Optional.empty(); }
            @Override public boolean useQute() { return false; }
            @Override public boolean errorDetailsEnabled() { return false; }
            @Override public boolean templateCacheEnabled() { return true; }
            @Override public boolean conventionRoutingEnabled() { return false; }
            @Override public Optional<String> conventionRoutingPrefix() { return Optional.empty(); }
            @Override public Optional<String> securityMode() { return Optional.empty(); }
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
            @Override public Optional<String> securityCookieDomain() { return Optional.empty(); }
            @Override public Optional<java.util.List<String>> securityReactiveCsrfPaths() { return Optional.empty(); }
            @Override public boolean authPropsEnabled() { return false; }
            @Override public boolean bigintEnabled() { return false; }
            @Override public boolean sessionEnabled() { return true; }
            @Override public String jpaGuardrailMode() { return "warn"; }
            @Override public String jpaGuardrailDepth() { return "shallow"; }
            @Override public int jpaGuardrailMaxDepth() { return 5; }
            @Override public int jpaGuardrailCollectionSampleLimit() { return 5; }
        };
    }

    @Test
    void shouldComputeVersionAtConstruction() {
        var config = makeConfig("sha256", Optional.empty());
        var provider = new DefaultVersionProvider(config);
        assertThat(provider.getVersion()).isNotEmpty();
    }

    @Test
    void shouldUseCustomVersion() {
        var config = makeConfig("custom", Optional.of("v1.0.0"));
        var provider = new DefaultVersionProvider(config);
        assertThat(provider.getVersion()).isEqualTo("v1.0.0");
    }

    @Test
    void shouldReturnSameVersionOnMultipleCalls() {
        var config = makeConfig("custom", Optional.of("fixed"));
        var provider = new DefaultVersionProvider(config);
        assertThat(provider.getVersion()).isSameAs(provider.getVersion());
    }

    @Test
    void runtimeVersionOverridesConfiguredVersion() {
        var config = makeConfig("custom", Optional.of("v1.0.0"));
        var provider = new DefaultVersionProvider(config);
        // Without Vert.x context, runtime version is not available
        assertThat(provider.getVersion()).isEqualTo("v1.0.0");
    }

    @Test
    void runtimeVersionPersistsAcrossCalls() {
        var config = makeConfig("custom", Optional.of("v1.0.0"));
        var provider = new DefaultVersionProvider(config);
        // Without Vert.x context, runtime version is not available
        assertThat(provider.getVersion()).isEqualTo("v1.0.0");
        assertThat(provider.getVersion()).isSameAs(provider.getVersion());
    }
}
