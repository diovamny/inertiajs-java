package io.github.diovamny.spring.inertia.config;

import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.context.annotation.Scope;
import org.springframework.context.annotation.ScopedProxyMode;
import org.springframework.web.context.WebApplicationContext;

import tools.jackson.databind.ObjectMapper;

import io.github.diovamny.spring.inertia.api.Inertia;
import io.github.diovamny.spring.inertia.cache.CachedPropStore;
import io.github.diovamny.spring.inertia.internal.ErrorResponseFactory;
import io.github.diovamny.spring.inertia.internal.InertiaImpl;
import io.github.diovamny.spring.inertia.internal.JacksonJsonProvider;
import io.github.diovamny.spring.inertia.internal.SpringFlashStore;
import io.github.diovamny.spring.inertia.mvc.ConventionComponentResolver;
import io.github.diovamny.spring.inertia.mvc.InertiaCsrfFilter;
import io.github.diovamny.spring.inertia.mvc.InertiaFilter;
import io.github.diovamny.spring.inertia.mvc.InertiaInterceptor;
import io.github.diovamny.spring.inertia.mvc.InertiaReturnValueHandler;
import io.github.diovamny.spring.inertia.nativex.InertiaRuntimeHints;
import io.github.diovamny.spring.inertia.protocol.InertiaHeaderExtractor;
import io.github.diovamny.spring.inertia.protocol.MergePropProcessor;
import io.github.diovamny.spring.inertia.protocol.OncePropRegistry;
import io.github.diovamny.spring.inertia.protocol.PageObjectBuilder;
import io.github.diovamny.spring.inertia.protocol.PartialReloadProcessor;
import io.github.diovamny.spring.inertia.protocol.RedirectProcessor;
import io.github.diovamny.spring.inertia.protocol.ResponseProcessor;
import io.github.diovamny.spring.inertia.protocol.SharedDataRegistry;
import io.github.diovamny.spring.inertia.renderer.HtmlRenderer;
import io.github.diovamny.spring.inertia.renderer.SsrClient;
import io.github.diovamny.spring.inertia.security.InertiaCsrfService;
import io.github.diovamny.inertia.core.guardrail.JpaEntityGuardrail;
import io.github.diovamny.inertia.core.guardrail.PropGuardrail;
import io.github.diovamny.inertia.core.spi.ComponentTransformer;
import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.spring.inertia.spi.InertiaSharedDataContributor;
import io.github.diovamny.inertia.core.spi.JsonProvider;
import io.github.diovamny.inertia.core.spi.UrlResolver;
import io.github.diovamny.spring.inertia.validation.InertiaValidationHandler;
import io.github.diovamny.spring.inertia.validation.PrecognitionHandler;
import io.github.diovamny.spring.inertia.version.ManifestVersionProvider;
import io.github.diovamny.spring.inertia.version.StaticVersionProvider;
import io.github.diovamny.spring.inertia.version.VersionProvider;

/**
 * Auto-configuration of the Inertia Spring adapter: registers the JSON
 * provider, the flash store, the version provider, the request-scoped
 * protocol beans, the MVC integration (interceptor, filters, return-value
 * handler) and the validation advice.
 */
@AutoConfiguration(after = JacksonAutoConfiguration.class)
@EnableConfigurationProperties(InertiaProperties.class)
@ImportRuntimeHints(InertiaRuntimeHints.class)
public class InertiaAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public CachedPropStore cachedPropStore() {
        return new CachedPropStore();
    }

    @Bean
    @ConditionalOnMissingBean
    public PropGuardrail inertiaPropGuardrail(InertiaProperties properties) {
        var jpa = properties.getGuardrails().getJpa();
        return new JpaEntityGuardrail(
            JpaEntityGuardrail.parse(jpa.getMode()),
            JpaEntityGuardrail.parseDepth(jpa.getDepth()),
            jpa.getMaxDepth(),
            jpa.getCollectionSampleLimit(),
            io.github.diovamny.inertia.core.guardrail.JpaEntityGuardrail.isJpaPresent());
    }

    @Bean
    @ConditionalOnMissingBean
    public JsonProvider inertiaJsonProvider(ObjectMapper objectMapper, InertiaProperties properties) {
        return new JacksonJsonProvider(objectMapper, properties.isBigintEnabled());
    }

    @Bean
    @ConditionalOnMissingBean
    public FlashStore inertiaFlashStore() {
        return new SpringFlashStore();
    }

    @Bean
    @ConditionalOnMissingBean
    public VersionProvider inertiaVersionProvider(InertiaProperties properties) {
        if ("vite-manifest".equalsIgnoreCase(properties.getVersionStrategy())) {
            return new ManifestVersionProvider();
        }
        return new StaticVersionProvider(properties);
    }

    @Bean
    public InertiaConfigValidator inertiaConfigValidator(InertiaProperties properties,
            org.springframework.core.env.Environment environment) {
        return new InertiaConfigValidator(properties, environment);
    }

    @Bean
    @ConditionalOnMissingBean
    public io.github.diovamny.spring.inertia.security.InertiaSecurityGuard inertiaSecurityGuard(
            InertiaProperties properties) {
        return new io.github.diovamny.spring.inertia.security.InertiaSecurityGuard(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public InertiaHeaderExtractor inertiaHeaderExtractor() {
        return new InertiaHeaderExtractor();
    }

    @Bean
    @ConditionalOnMissingBean
    public PartialReloadProcessor partialReloadProcessor() {
        return new PartialReloadProcessor();
    }

    @Bean
    @ConditionalOnMissingBean
    public MergePropProcessor mergePropProcessor() {
        return new MergePropProcessor();
    }

    @Bean
    @Scope(value = WebApplicationContext.SCOPE_REQUEST, proxyMode = ScopedProxyMode.TARGET_CLASS)
    public SharedDataRegistry sharedDataRegistry() {
        return new SharedDataRegistry();
    }

    @Bean
    @Scope(value = WebApplicationContext.SCOPE_REQUEST, proxyMode = ScopedProxyMode.TARGET_CLASS)
    public OncePropRegistry oncePropRegistry() {
        return new OncePropRegistry();
    }

    @Bean
    @Scope(value = WebApplicationContext.SCOPE_REQUEST, proxyMode = ScopedProxyMode.TARGET_CLASS)
    public RedirectProcessor redirectProcessor(FlashStore flashStore) {
        return new RedirectProcessor(flashStore);
    }

    @Bean
    @ConditionalOnMissingBean(ComponentTransformer.class)
    @ConditionalOnProperty(prefix = "inertia", name = "convention-routing-enabled", havingValue = "true")
    public ComponentTransformer conventionComponentResolver(InertiaProperties properties) {
        return new ConventionComponentResolver(properties);
    }

    @Bean
    @Scope(value = WebApplicationContext.SCOPE_REQUEST, proxyMode = ScopedProxyMode.TARGET_CLASS)
    public PageObjectBuilder pageObjectBuilder(InertiaProperties properties,
            SharedDataRegistry sharedDataRegistry,
            OncePropRegistry oncePropRegistry,
            PartialReloadProcessor partialReloadProcessor,
            MergePropProcessor mergePropProcessor,
            FlashStore flashStore,
            VersionProvider versionProvider,
            ObjectProvider<ComponentTransformer> componentTransformer,
            ObjectProvider<UrlResolver> urlResolver,
            ObjectProvider<io.github.diovamny.inertia.core.head.HeadBuilder> headBuilder,
            ObjectProvider<io.micrometer.core.instrument.MeterRegistry> meterRegistry,
            ObjectProvider<PropGuardrail> propGuardrail) {
        var builder = new PageObjectBuilder(properties, sharedDataRegistry, oncePropRegistry,
            partialReloadProcessor, mergePropProcessor, flashStore, versionProvider,
            componentTransformer.getIfAvailable(), urlResolver.getIfAvailable());
        builder.setHeadBuilder(headBuilder.getIfAvailable());
        builder.setMetrics(inertiaMetrics(meterRegistry));
        builder.setPropGuardrail(propGuardrail.getIfAvailable());
        return builder;
    }

    @Bean
    @ConditionalOnMissingBean
    public io.github.diovamny.spring.inertia.metrics.InertiaMetrics inertiaMetrics(
            ObjectProvider<io.micrometer.core.instrument.MeterRegistry> meterRegistry) {
        return new io.github.diovamny.spring.inertia.metrics.InertiaMetrics(
            meterRegistry.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean
    @org.springframework.web.context.annotation.RequestScope
    public io.github.diovamny.inertia.core.head.HeadBuilder headBuilder(
            InertiaProperties properties) {
        return new io.github.diovamny.inertia.core.head.HeadBuilder()
            .titleTemplate(properties.getMetaTitleTemplate());
    }

    @Bean
    @Scope(value = WebApplicationContext.SCOPE_REQUEST, proxyMode = ScopedProxyMode.TARGET_CLASS)
    public ResponseProcessor responseProcessor(PageObjectBuilder pageObjectBuilder,
            JsonProvider jsonProvider, HtmlRenderer htmlRenderer, InertiaProperties properties,
            io.github.diovamny.spring.inertia.metrics.InertiaMetrics metrics,
            org.springframework.core.env.Environment environment,
            ObjectProvider<PropGuardrail> propGuardrail) {
        var processor = new ResponseProcessor(pageObjectBuilder, jsonProvider, htmlRenderer, properties);
        processor.setMetrics(metrics);
        processor.setPropGuardrail(propGuardrail.getIfAvailable());
        boolean devOrTest = java.util.Arrays.stream(environment.getActiveProfiles())
            .anyMatch(p -> "dev".equalsIgnoreCase(p) || "test".equalsIgnoreCase(p));
        processor.setPageSizeHeadersEnabled(devOrTest);
        return processor;
    }

    @Bean
    @ConditionalOnMissingBean
    public SsrClient ssrClient(InertiaProperties properties, JsonProvider jsonProvider,
            io.github.diovamny.spring.inertia.metrics.InertiaMetrics metrics) {
        var client = new SsrClient(properties, jsonProvider);
        client.setMetrics(metrics);
        return client;
    }

    @Bean
      @ConditionalOnMissingBean
      public HtmlRenderer htmlRenderer(InertiaProperties properties, JsonProvider jsonProvider,
            SsrClient ssrClient,
            org.springframework.beans.factory.ObjectProvider<io.github.diovamny.inertia.core.spi.NonceProvider> nonceProviders,
            io.github.diovamny.spring.inertia.metrics.InertiaMetrics metrics,
            io.github.diovamny.spring.inertia.renderer.SsrCachePolicy ssrCachePolicy) {
          var renderer = new HtmlRenderer(properties, jsonProvider, ssrClient, nonceProviders);
          renderer.setMetrics(metrics);
          renderer.setSsrCachePolicy(ssrCachePolicy);
          return renderer;
      }

    @Bean
    @ConditionalOnMissingBean
    public ErrorResponseFactory errorResponseFactory(JsonProvider jsonProvider,
            InertiaProperties properties, VersionProvider versionProvider) {
        return new ErrorResponseFactory(jsonProvider, properties, versionProvider);
    }

    @Bean
    @Scope(value = WebApplicationContext.SCOPE_REQUEST, proxyMode = ScopedProxyMode.TARGET_CLASS)
    public Inertia inertia(InertiaProperties properties, SharedDataRegistry sharedDataRegistry,
            OncePropRegistry oncePropRegistry, PartialReloadProcessor partialReloadProcessor,
            RedirectProcessor redirectProcessor, ResponseProcessor responseProcessor,
            FlashStore flashStore, CachedPropStore cachedPropStore,
            io.github.diovamny.inertia.core.head.HeadBuilder headBuilder,
            io.github.diovamny.spring.inertia.renderer.SsrCachePolicy ssrCachePolicy,
            VersionProvider versionProvider) {
        return new InertiaImpl(properties, sharedDataRegistry, oncePropRegistry,
            partialReloadProcessor, redirectProcessor, responseProcessor, flashStore,
            cachedPropStore, headBuilder, ssrCachePolicy, versionProvider);
    }

    @Bean
    @ConditionalOnMissingBean
    @org.springframework.web.context.annotation.RequestScope
    public io.github.diovamny.spring.inertia.renderer.SsrCachePolicy ssrCachePolicy() {
        return new io.github.diovamny.spring.inertia.renderer.SsrCachePolicy();
    }

    @Bean
    @ConditionalOnMissingBean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "inertia", name = "ssr-supervisor-enabled", havingValue = "true")
    public io.github.diovamny.spring.inertia.ssr.SsrSupervisorLifecycle ssrSupervisorLifecycle(
            InertiaProperties properties) {
        return new io.github.diovamny.spring.inertia.ssr.SsrSupervisorLifecycle(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public io.github.diovamny.spring.inertia.ssr.SsrHealthBean ssrHealthBean(
            InertiaProperties properties,
            io.github.diovamny.spring.inertia.renderer.SsrClient ssrClient,
            ObjectProvider<io.github.diovamny.spring.inertia.ssr.SsrSupervisorLifecycle> supervisorLifecycle) {
        return new io.github.diovamny.spring.inertia.ssr.SsrHealthBean(
            properties, ssrClient, supervisorLifecycle);
    }

    @Bean
    @ConditionalOnMissingBean
    public InertiaCsrfService inertiaCsrfService() {
        return new InertiaCsrfService();
    }

    @Bean
    @ConditionalOnMissingBean
    @org.springframework.context.annotation.Conditional(InertiaAdapterCsrfCondition.class)
    public InertiaCsrfFilter inertiaCsrfFilter(InertiaProperties properties,
            InertiaCsrfService csrfService, FlashStore flashStore) {
        return new InertiaCsrfFilter(properties, csrfService, flashStore);
    }

    @Bean
    @ConditionalOnMissingBean
    public InertiaFilter inertiaFilter(InertiaProperties properties) {
        return new InertiaFilter(properties, inertiaFlashStore());
    }

    /**
     * A01: reference live-prop publisher. Applications register their own
     * {@code LivePropPublisher} (Redis, Pusher, ...) to replace this in-JVM
     * bus; the adapter never depends on either.
     */
    @Bean
    @ConditionalOnMissingBean
    public io.github.diovamny.inertia.core.spi.LivePropPublisher livePropPublisher() {
        return new io.github.diovamny.inertia.core.spi.local.LocalLivePropPublisher();
    }

    @Bean
    @ConditionalOnMissingBean
    public InertiaInterceptor inertiaInterceptor(
            InertiaHeaderExtractor headerExtractor,
            ObjectProvider<List<InertiaSharedDataContributor>> contributorsProvider,
            ObjectProvider<SharedDataRegistry> sharedDataRegistryProvider) {
        return new InertiaInterceptor(headerExtractor, contributorsProvider, sharedDataRegistryProvider);
    }

    @Bean
    @ConditionalOnMissingBean
    public InertiaReturnValueHandler inertiaReturnValueHandler(ResponseProcessor responseProcessor,
            io.github.diovamny.spring.inertia.protocol.RedirectProcessor redirectProcessor) {
        return new InertiaReturnValueHandler(responseProcessor, redirectProcessor);
    }

    @Bean
    public InertiaWebMvcConfigurer inertiaWebMvcConfigurer(InertiaInterceptor interceptor,
            InertiaReturnValueHandler returnValueHandler) {
        return new InertiaWebMvcConfigurer(interceptor, returnValueHandler);
    }

    @Bean
    public PrecognitionHandler precognitionHandler(JsonProvider jsonProvider, FlashStore flashStore) {
        return new PrecognitionHandler(jsonProvider, flashStore);
    }

    @Bean
    public InertiaValidationHandler inertiaValidationHandler(ErrorResponseFactory errorResponseFactory) {
        return new InertiaValidationHandler(errorResponseFactory);
    }
}
