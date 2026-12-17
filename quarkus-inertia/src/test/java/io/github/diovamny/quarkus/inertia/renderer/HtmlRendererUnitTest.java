package io.github.diovamny.quarkus.inertia.renderer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.qute.QuteSerializer;
import io.quarkus.qute.Template;
import io.smallrye.mutiny.Uni;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.inject.Instance;

/** Pure unit coverage for the HTML shell renderer (PIT-visible, no Quarkus classloader). */
class HtmlRendererUnitTest {

    private InertiaConfig config;
    private SsrHandler ssrHandler;
    private HtmlRenderer renderer;
    private PageObject page;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() throws Exception {
        var serializer = mock(QuteSerializer.class);
        when(serializer.serialize(any())).thenReturn(Uni.createFrom().item("{\"component\":\"Users\"}"));
        var qute = mock(Instance.class);
        when(qute.isResolvable()).thenReturn(false);
        var nonces = mock(Instance.class);
        when(nonces.isUnsatisfied()).thenReturn(true);

        config = mock(InertiaConfig.class);
        lenient().when(config.maxPageBytes()).thenReturn(10_000_000L);
        lenient().when(config.pageSizeWarningBytes()).thenReturn(8_000_000L);
        lenient().when(config.useQute()).thenReturn(false);
        lenient().when(config.rootTemplate()).thenReturn("index.html");
        lenient().when(config.rootView()).thenReturn(Optional.empty());
        lenient().when(config.ssrEnabled()).thenReturn(false);
        lenient().when(config.ssrCacheEnabled()).thenReturn(false);
        lenient().when(config.ssrReadTimeout()).thenReturn(Duration.ofSeconds(2));

        ssrHandler = mock(SsrHandler.class);
        lenient().when(ssrHandler.isSsrEnabled()).thenReturn(false);

        renderer = new HtmlRenderer(mock(Template.class), serializer, qute, config, ssrHandler, nonces);
        var policy = mock(SsrCachePolicy.class);
        lenient().when(policy.ttlMillis()).thenReturn(null);
        set("ssrCachePolicy", policy);
        set("cachedTemplate", "<!DOCTYPE html><html><head><title>__INERTIA_PAGE_TITLE__</title>"
            + "__INERTIA_SSR_HEAD__</head><body><div id=\"app\">__INERTIA_SSR_BODY__</div>"
            + "<script type=\"application/json\" data-page=\"app\" __INERTIA_CSP_NONCE__>"
            + "__INERTIA_PAGE_JSON__</script></body></html>");

        page = new PageObject("Users/Index", Map.of(), "/users", "v1", null, null,
            null, null, null, null, null, null, null, null, Map.of("title", "Home"),
            false, false, false, null, null);
    }

    private void set(String name, Object value) throws Exception {
        var field = HtmlRenderer.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(renderer, value);
    }

    @Test
    void rendersCsrShellWithPayloadOnce() {
        var html = renderer.render(page).await().indefinitely();
        assertThat(html).contains("<div id=\"app\">")
            .contains("<script type=\"application/json\" data-page=\"app\"")
            .contains("\"component\":\"Users\"")
            .contains("<title>Home</title>");
        assertThat(html).doesNotContain("data-page=\"{");
    }

    @Test
    void synchronousRenderUsesTheSameShell() {
        var html = renderer.renderSync(page, "{\"component\":\"Users\"}");
        assertThat(html).contains("data-page=\"app\"").contains("</html>");
    }

    @Test
    void ssrSuccessInjectsBodyAndHead() {
        when(ssrHandler.isSsrEnabled()).thenReturn(true);
        var ssr = new JsonObject().put("body", "<div id=\"app\" data-server-rendered=\"true\">SSR</div>")
            .put("head", java.util.List.of("<title data-inertia=\"title\">SSR</title>"));
        when(ssrHandler.render(any(JsonObject.class))).thenReturn(Uni.createFrom().item(ssr));

        var html = renderer.render(page).await().indefinitely();
        assertThat(html).contains("data-server-rendered=\"true\"").contains("SSR");
    }

    @Test
    void ssrFailureFallsBackToClientRendering() {
        when(ssrHandler.isSsrEnabled()).thenReturn(true);
        when(ssrHandler.render(any(JsonObject.class)))
            .thenReturn(Uni.createFrom().failure(new IllegalStateException("sidecar down")));
        var html = renderer.renderSync(page, "{\"component\":\"Users\"}");
        assertThat(html).contains("data-page=\"app\"");
    }

    @Test
    void nonceHelpersEscapeAndTrim() {
        assertThat(HtmlRenderer.nonceAttribute(null)).isEmpty();
        assertThat(HtmlRenderer.nonceAttribute("  ")).isEmpty();
        assertThat(HtmlRenderer.nonceAttribute("a\"b")).isEqualTo("nonce=\"a&quot;b\"");
        assertThat(renderer.currentNonce()).isNull();
    }

    @Test
    void cacheTtlPrefersPolicyThenConfig() throws Exception {
        var policy = mock(SsrCachePolicy.class);
        when(policy.ttlMillis()).thenReturn(500L);
        set("ssrCachePolicy", policy);
        assertThat(renderer.ssrCacheTtlMillis()).isEqualTo(500L);

        set("ssrCachePolicy", null);
        when(config.ssrCacheEnabled()).thenReturn(true);
        when(config.ssrCacheTtl()).thenReturn(Duration.ofSeconds(3));
        assertThat(renderer.ssrCacheTtlMillis()).isEqualTo(3000L);

        when(config.ssrCacheEnabled()).thenReturn(false);
        assertThat(renderer.ssrCacheTtlMillis()).isNull();
    }

    /**
     * A03.3: the identity context is part of the SSR cache key. Two different
     * sessions racing over the same page JSON must not share a fragment.
     */
    @Test
    void identityContextChangesTheCacheKey() {
        assertThat(io.github.diovamny.inertia.core.ssr.SsrResponseCache
            .key("{\"component\":\"Home\"}", "s-a"))
            .isNotEqualTo(io.github.diovamny.inertia.core.ssr.SsrResponseCache
                .key("{\"component\":\"Home\"}", "s-b"));
        assertThat(SsrCachePolicy.NO_CACHE).isEqualTo("\u0000NO_CACHE");
    }

    /**
     * A03.3: a response flagged {@link SsrCachePolicy#NO_CACHE} is neither
     * stored nor read back, so the sidecar is asked again every time.
     */
    @Test
    void noCacheSentinelBypassesTheCache() throws Exception {
        when(ssrHandler.isSsrEnabled()).thenReturn(true);
        var ssr = new JsonObject().put("body", "<div id=\"app\" data-server-rendered=\"true\">SSR</div>");
        when(ssrHandler.render(any(JsonObject.class))).thenReturn(Uni.createFrom().item(ssr));

        var policy = mock(SsrCachePolicy.class);
        lenient().when(policy.ttlMillis()).thenReturn(60_000L);
        lenient().when(policy.identityContext()).thenReturn(SsrCachePolicy.NO_CACHE);
        set("ssrCachePolicy", policy);

        renderer.renderSync(page, "{\"component\":\"Users\"}");
        renderer.renderSync(page, "{\"component\":\"Users\"}");

        org.mockito.Mockito.verify(ssrHandler, org.mockito.Mockito.times(2))
            .render(any(JsonObject.class));
    }
}
