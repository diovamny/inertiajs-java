package io.github.diovamny.quarkus.inertia.renderer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.inertia.core.spi.NonceProvider;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.qute.QuteSerializer;
import io.quarkus.qute.Engine;
import io.quarkus.qute.Template;
import io.smallrye.mutiny.Uni;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.inject.Instance;

/** Covers the SSR, Qute, template-resolution and placeholder branches. */
class HtmlRendererCoverageUnitTest {

    private InertiaConfig config;
    private SsrHandler ssrHandler;
    private QuteSerializer serializer;
    private Instance<Engine> quteEngine;
    private Instance<NonceProvider> nonces;
    private Template rootTemplate;
    private io.quarkus.qute.TemplateInstance templateInstance;
    private SsrCachePolicy policy;
    private HtmlRenderer renderer;
    private PageObject page;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() throws Exception {
        serializer = mock(QuteSerializer.class);
        lenient().when(serializer.serialize(any()))
            .thenReturn(Uni.createFrom().item("{\"component\":\"Users/Index\"}"));

        quteEngine = mock(Instance.class);
        lenient().when(quteEngine.isResolvable()).thenReturn(false);

        nonces = mock(Instance.class);
        lenient().when(nonces.isUnsatisfied()).thenReturn(true);

        config = mock(InertiaConfig.class);
        lenient().when(config.maxPageBytes()).thenReturn(10_000_000L);
        lenient().when(config.pageSizeWarningBytes()).thenReturn(8_000_000L);
        lenient().when(config.useQute()).thenReturn(false);
        lenient().when(config.rootTemplate()).thenReturn("index.html");
        lenient().when(config.rootView()).thenReturn(Optional.empty());
        lenient().when(config.ssrEnabled()).thenReturn(false);
        lenient().when(config.ssrCacheEnabled()).thenReturn(false);
        lenient().when(config.ssrCacheTtl()).thenReturn(Duration.ofSeconds(30));
        lenient().when(config.ssrReadTimeout()).thenReturn(Duration.ofSeconds(2));

        ssrHandler = mock(SsrHandler.class);
        lenient().when(ssrHandler.isSsrEnabled()).thenReturn(false);

        rootTemplate = mock(Template.class);
        templateInstance = mock(io.quarkus.qute.TemplateInstance.class);
        lenient().when(rootTemplate.data(anyString(), any())).thenReturn(templateInstance);
        lenient().when(templateInstance.data(anyString(), any())).thenReturn(templateInstance);
        lenient().when(templateInstance.render()).thenReturn("<html>QUTE</html>");

        renderer = new HtmlRenderer(rootTemplate, serializer, quteEngine, config, ssrHandler,
            nonces);
        policy = mock(SsrCachePolicy.class);
        lenient().when(policy.ttlMillis()).thenReturn(null);
        renderer.ssrCachePolicy = policy;
        setCachedTemplate("<!DOCTYPE html><html><head><title>__INERTIA_PAGE_TITLE__</title>"
            + "__INERTIA_SSR_HEAD__</head><body><div id=\"app\">__INERTIA_SSR_BODY__</div>"
            + "<script type=\"application/json\" data-page=\"app\" __INERTIA_CSP_NONCE__>"
            + "__INERTIA_PAGE_JSON__</script></body></html>");

        page = new PageObject("Users/Index", Map.of(), "/users", "v1", null, null,
            null, null, null, null, null, null, null, null,
            Map.of("title", "A & B <home> \"quoted\""), false, false, false, null, null);
    }

    private void setCachedTemplate(String template) throws Exception {
        var field = HtmlRenderer.class.getDeclaredField("cachedTemplate");
        field.setAccessible(true);
        field.set(renderer, template);
    }

    private void runOnVertxContext(Runnable action) {
        Vertx vertx = Vertx.vertx();
        var future = new CompletableFuture<Void>();
        vertx.getOrCreateContext().runOnContext(ignored -> {
            try {
                action.run();
                future.complete(null);
            } catch (Throwable failure) {
                future.completeExceptionally(failure);
            }
        });
        try {
            future.orTimeout(10, TimeUnit.SECONDS).join();
        } finally {
            vertx.close();
        }
    }

    @Test
    void syncSsrSuccessPopulatesAndReusesTheCache() {
        when(ssrHandler.isSsrEnabled()).thenReturn(true);
        when(policy.ttlMillis()).thenReturn(60_000L);
        var ssr = new JsonObject()
            .put("body", "<div id=\"app\" data-server-rendered=\"true\">SSR</div>")
            .put("head", new JsonArray()
                .add("<meta name=\"a\" content=\"b\">")
                .add(new JsonArray().add("link").add(new JsonObject().put("rel", "stylesheet")
                    .put("href", null)).add(null))
                .add(new JsonArray().add("script").add(new JsonObject().put("src", "app.js"))
                    .add("body()")));
        when(ssrHandler.render(any(JsonObject.class))).thenReturn(Uni.createFrom().item(ssr));

        var html = renderer.renderSync(page, "{\"component\":\"Users/Index\"}");
        assertThat(html).contains("data-server-rendered=\"true\"")
            .contains("<meta name=\"a\" content=\"b\">")
            .contains("<link>")
            .contains("<script>body()</script>")
            .contains("A &amp; B &lt;home&gt; &quot;quoted&quot;");

        var cached = renderer.renderSync(page, "{\"component\":\"Users/Index\"}");
        assertThat(cached).contains("data-server-rendered=\"true\"");
        verify(ssrHandler, times(1)).render(any(JsonObject.class));
    }

    @Test
    void asyncSsrSupportsListAndStringHeadsAndCacheHits() {
        when(ssrHandler.isSsrEnabled()).thenReturn(true);
        when(policy.ttlMillis()).thenReturn(60_000L);
        when(ssrHandler.render(any(JsonObject.class))).thenReturn(Uni.createFrom().item(
            new JsonObject().put("body", "<div id=\"app\">LIST</div>")
                .put("head", List.of(new JsonArray().add("meta").add(Map.of())
                    .add("content")))));

        assertThat(renderer.render(page).await().indefinitely())
            .contains("LIST").contains("<meta>content</meta>");
        assertThat(renderer.render(page).await().indefinitely()).contains("LIST");

        when(ssrHandler.render(any(JsonObject.class))).thenReturn(Uni.createFrom().item(
            new JsonObject().put("body", "<div id=\"app\">STRING</div>")
                .put("head", "<title>x</title>")));
        assertThat(renderer.renderSync(page, "{\"other\":1}"))
            .contains("STRING").contains("<title>x</title>");
    }

    @Test
    void headWithoutFragmentsAndSsrWithoutBodyFallBack() {
        when(ssrHandler.isSsrEnabled()).thenReturn(true);
        when(ssrHandler.render(any(JsonObject.class))).thenReturn(Uni.createFrom().item(
            new JsonObject().put("head", new JsonArray())));
        assertThat(renderer.renderSync(page, "{}")).contains("data-page=\"app\"");

        when(ssrHandler.render(any(JsonObject.class))).thenReturn(Uni.createFrom().item(
            new JsonObject().put("head", "plain")));
        assertThat(renderer.renderSync(page, "{}")).contains("plain");
    }

    @Test
    void rootRegionTemplateHandlesCsrAndSsrBodies() throws Exception {
        setCachedTemplate("<html><head>__INERTIA_SSR_HEAD__</head><body>"
            + "__INERTIA_ROOT__ __INERTIA_PAGE__</body></html>");
        assertThat(renderer.renderSync(page, "{\"component\":\"Users/Index\"}"))
            .contains("<div id=\"app\"></div>")
            .contains("<script type=\"application/json\" data-page=\"app\">");

        when(ssrHandler.isSsrEnabled()).thenReturn(true);
        when(ssrHandler.render(any(JsonObject.class))).thenReturn(Uni.createFrom().item(
            new JsonObject().put("body", "<div id=\"app\" data-server-rendered=\"true\">X</div>")));
        assertThat(renderer.renderSync(page, "{}"))
            .contains("data-server-rendered=\"true\"").doesNotContain("<div id=\"app\"></div>");
    }

    @Test
    void viewDataOverridesAndRootViewOverrideAreResolved() throws Exception {
        setCachedTemplate("<html><body>__VIEW_FOO__|__VIEW_MISSING__|__INERTIA_PAGE_TITLE__"
            + "</body></html>");

        runOnVertxContext(() -> {
            var ctx = Vertx.currentContext();
            var viewData = new java.util.HashMap<String, Object>();
            viewData.put("foo", "a<b");
            viewData.put("missing", null);
            ctx.putLocal("inertia-view-data", viewData);
            var html = renderer.renderSync(page, "{}");
            assertThat(html).contains("a&lt;b")
                .contains("A &amp; B &lt;home&gt; &quot;quoted&quot;");
        });
    }

    @Test
    void contextRootViewOverrideLoadsTheNamedTemplate() {
        runOnVertxContext(() -> {
            Vertx.currentContext().putLocal("inertia-root-view", "index.html");
            var html = renderer.renderSync(page, "{}");
            assertThat(html).contains("<!DOCTYPE html>").contains("id=\"app\"");
        });
    }

    @Test
    void quteRenderingUsesViewDataAndNonce() {
        when(config.useQute()).thenReturn(true);
        when(quteEngine.isResolvable()).thenReturn(true);
        when(quteEngine.get()).thenReturn(mock(Engine.class));
        var provider = mock(NonceProvider.class);
        when(provider.nonce()).thenReturn("  nonce123  ");
        when(nonces.isUnsatisfied()).thenReturn(false);
        when(nonces.iterator()).thenReturn(List.of(provider).iterator());

        runOnVertxContext(() -> {
            var ctx = Vertx.currentContext();
            ctx.putLocal("inertia-view-data", Map.of("foo", "bar"));
            assertThat(renderer.renderSync(page, "{}")).isEqualTo("<html>QUTE</html>");
        });
    }

    @Test
    void templateResolutionFallsBackThroughOverridesAndConfiguredNames() {
        when(config.rootTemplate()).thenReturn("index.html");
        assertThat(renderer.renderSync(page, "{}")).contains("data-page=\"app\"");

        when(config.rootTemplate()).thenReturn("does-not-exist");
        assertThat(renderer.renderSync(page, "{}")).contains("data-page=\"app\"");

        when(config.rootView()).thenReturn(Optional.of("index"));
        assertThat(renderer.renderSync(page, "{}")).contains("data-page=\"app\"");

        when(config.rootView()).thenReturn(Optional.of("index.html"));
        assertThat(renderer.renderSync(page, "{}")).contains("data-page=\"app\"");
    }

    @Test
    void nonceProvidersYieldFirstUsableValue() {
        var blank = mock(NonceProvider.class);
        when(blank.nonce()).thenReturn("   ");
        var value = mock(NonceProvider.class);
        when(value.nonce()).thenReturn(" abc ");
        when(nonces.isUnsatisfied()).thenReturn(false);
        when(nonces.iterator()).thenReturn(List.of(blank, value).iterator());

        assertThat(renderer.currentNonce()).isEqualTo("abc");
    }
}
