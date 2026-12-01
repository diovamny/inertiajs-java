package io.github.diovamny.quarkus.inertia.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.head.HeadBuilder;
import io.github.diovamny.inertia.core.model.LivePropListener;
import io.github.diovamny.inertia.core.model.MergePlan;
import io.github.diovamny.inertia.core.result.InertiaLocationResult;
import io.github.diovamny.inertia.core.result.InertiaPageResult;
import io.github.diovamny.inertia.core.result.InertiaRedirectResult;
import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.quarkus.inertia.api.ProvidesInertiaProperties;
import io.github.diovamny.quarkus.inertia.cache.CachedPropStore;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.protocol.MergePropProcessor;
import io.github.diovamny.quarkus.inertia.protocol.OncePropRegistry;
import io.github.diovamny.quarkus.inertia.protocol.PageObjectBuilder;
import io.github.diovamny.quarkus.inertia.protocol.RedirectProcessor;
import io.github.diovamny.quarkus.inertia.protocol.ResponseProcessor;
import io.github.diovamny.quarkus.inertia.protocol.SharedDataRegistry;
import io.github.diovamny.quarkus.inertia.api.RenderContext;
import io.github.diovamny.quarkus.inertia.renderer.SsrCachePolicy;
import io.github.diovamny.quarkus.inertia.version.VersionProvider;
import io.github.diovamny.quarkus.inertia.vertx.ReactiveResponseWriter;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.ws.rs.core.Response;

/**
 * Pure unit coverage for the adapter's default {@link Inertia} implementation.
 * CDI beans loaded by Quarkus are not visible to the JaCoCo agent, so the
 * delegation methods are exercised here with mocked collaborators.
 */
class InertiaImplUnitTest {

    private enum Page { Users, Orders }

    private PageObjectBuilder pageBuilder;
    private ResponseProcessor responseProcessor;
    private SharedDataRegistry sharedData;
    private RedirectProcessor redirectProcessor;
    private VersionProvider versionProvider;
    private OncePropRegistry oncePropRegistry;
    private FlashStore flashStore;
    private CachedPropStore cachedPropStore;
    private ReactiveResponseWriter reactiveWriter;
    private InertiaImpl inertia;

    @BeforeEach
    void setUp() throws Exception {
        pageBuilder = mock(PageObjectBuilder.class);
        responseProcessor = mock(ResponseProcessor.class);
        sharedData = mock(SharedDataRegistry.class);
        redirectProcessor = mock(RedirectProcessor.class);
        versionProvider = mock(VersionProvider.class);
        oncePropRegistry = mock(OncePropRegistry.class);
        flashStore = mock(FlashStore.class);
        cachedPropStore = mock(CachedPropStore.class);
        reactiveWriter = mock(ReactiveResponseWriter.class);
        var mergeProcessor = mock(MergePropProcessor.class);
        var config = mock(InertiaConfig.class);

        var page = mock(io.github.diovamny.inertia.core.model.PageObject.class);
        lenient().when(pageBuilder.build(anyString(), any())).thenReturn(Uni.createFrom().item(page));
        lenient().when(pageBuilder.build(anyString(), any(), anyBoolean())).thenReturn(Uni.createFrom().item(page));
        lenient().when(pageBuilder.buildSync(anyString(), any())).thenReturn(page);
        lenient().when(pageBuilder.buildSync(anyString(), any(), anyBoolean())).thenReturn(page);
        lenient().when(pageBuilder.createRenderContext(anyString())).thenReturn(mock(RenderContext.class));
        lenient().when(responseProcessor.process(any())).thenReturn(Uni.createFrom().item("ok"));
        lenient().when(responseProcessor.processSync(any())).thenReturn(Response.ok().build());
        lenient().when(redirectProcessor.process(anyString())).thenReturn(Uni.createFrom().item("ok"));
        lenient().when(redirectProcessor.process(anyString(), anyBoolean())).thenReturn(Uni.createFrom().item("ok"));
        lenient().when(redirectProcessor.external(anyString())).thenReturn(Uni.createFrom().item("ok"));
        lenient().when(redirectProcessor.back()).thenReturn(Uni.createFrom().item("ok"));
        lenient().when(redirectProcessor.back(anyString())).thenReturn(Uni.createFrom().item("ok"));
        lenient().when(redirectProcessor.back(anyInt(), anyString())).thenReturn(Uni.createFrom().item("ok"));
        lenient().when(redirectProcessor.back(anyInt(), any(Map.class))).thenReturn(Uni.createFrom().item("ok"));
        lenient().when(redirectProcessor.back(anyInt(), any(Map.class), anyString()))
            .thenReturn(Uni.createFrom().item("ok"));
        lenient().when(redirectProcessor.processSync(anyString())).thenReturn(Response.ok().build());
        lenient().when(redirectProcessor.processSync(anyString(), anyBoolean())).thenReturn(Response.ok().build());
        lenient().when(redirectProcessor.externalSync(anyString())).thenReturn(Response.ok().build());
        lenient().when(redirectProcessor.backSync()).thenReturn(Response.ok().build());
        lenient().when(redirectProcessor.backSync(anyString())).thenReturn(Response.ok().build());
        lenient().when(redirectProcessor.backSync(anyInt(), anyString())).thenReturn(Response.ok().build());
        lenient().when(redirectProcessor.backSync(anyInt(), any(Map.class))).thenReturn(Response.ok().build());
        lenient().when(redirectProcessor.backSync(anyInt(), any(Map.class), anyString()))
            .thenReturn(Response.ok().build());
        lenient().when(versionProvider.getVersion()).thenReturn("v1");
        lenient().when(sharedData.getDeferredPropGroups()).thenReturn(Map.of());
        lenient().when(sharedData.getShared()).thenReturn(Map.of());
        lenient().when(sharedData.getShared(anyString(), any())).thenReturn("shared");
        lenient().when(flashStore.get(anyString(), any())).thenReturn("flash");
        lenient().when(flashStore.pull(anyString(), any())).thenReturn("flash");

        inertia = new InertiaImpl(pageBuilder, responseProcessor, sharedData, redirectProcessor,
            versionProvider, oncePropRegistry, mergeProcessor, flashStore, cachedPropStore,
            config, reactiveWriter);
        setField("ssrCachePolicy", mock(SsrCachePolicy.class));
        setField("headBuilder", new HeadBuilder());
    }

    private void setField(String name, Object value) throws Exception {
        var field = InertiaImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(inertia, value);
    }

    @Test
    void reactiveRenderOverloadsDelegate() {
        assertThat(inertia.render()).isNotNull();
        assertThat(inertia.render(Map.of("a", 1))).isNotNull();
        assertThat(inertia.render(Page.Users)).isNotNull();
        assertThat(inertia.render(Page.Orders, Map.of("b", 2))).isNotNull();
        assertThat(inertia.render("Users")).isNotNull();
        assertThat(inertia.render("Users", Map.of(), 201)).isNotNull();
        assertThat(inertia.render("Users", 202)).isNotNull();
        assertThat(inertia.render(Page.Users, 203)).isNotNull();
        assertThat(inertia.render(Page.Orders, Map.of(), 204)).isNotNull();

        var provider = mock(ProvidesInertiaProperties.class);
        lenient().when(provider.toInertiaProperties(any())).thenReturn(Map.of("p", 1));
        assertThat(inertia.render(provider)).isNotNull();
        assertThat(inertia.render("Users", provider)).isNotNull();

        var pageResult = mock(InertiaPageResult.class);
        lenient().when(pageResult.meta()).thenReturn(Map.of());
        lenient().when(pageResult.component()).thenReturn("Users");
        lenient().when(pageResult.props()).thenReturn(Map.of());
        assertThat(inertia.render(pageResult)).isNotNull();
        verify(pageBuilder, org.mockito.Mockito.atLeastOnce()).build(anyString(), any());
    }

    @Test
    void synchronousRenderOverloadsDelegate() {
        assertThat(inertia.renderSync()).isNotNull();
        assertThat(inertia.renderSync(Map.of("a", 1))).isNotNull();
        assertThat(inertia.renderSync("Users")).isNotNull();
        assertThat(inertia.renderSync("Users", Map.of(), 201)).isNotNull();
        assertThat(inertia.renderSync("Users", 202)).isNotNull();
        assertThat(inertia.renderSync(Page.Users)).isNotNull();
        assertThat(inertia.renderSync(Page.Users, Map.of())).isNotNull();
        assertThat(inertia.renderSync(Page.Users, 203)).isNotNull();
        assertThat(inertia.renderSync(Page.Orders, Map.of(), 204)).isNotNull();

        var provider = mock(ProvidesInertiaProperties.class);
        lenient().when(provider.toInertiaProperties(any())).thenReturn(Map.of("p", 1));
        assertThat(inertia.renderSync(provider)).isNotNull();
        assertThat(inertia.renderSync("Users", provider)).isNotNull();
        verify(responseProcessor, org.mockito.Mockito.atLeastOnce()).processSync(any());
    }

    @Test
    void redirectAndBackOverloadsDelegate() {
        assertThat(inertia.redirect("/users")).isNotNull();
        assertThat(inertia.redirect("/users", true)).isNotNull();
        assertThat(inertia.redirect(new InertiaRedirectResult("/users", false))).isNotNull();
        assertThat(inertia.back()).isNotNull();
        assertThat(inertia.back("/users")).isNotNull();
        assertThat(inertia.back(303, "/users")).isNotNull();
        assertThat(inertia.back(303, Map.of("X-Test", "v"))).isNotNull();
        assertThat(inertia.back(303, Map.of("X-Test", "v"), "/users")).isNotNull();
        assertThat(inertia.location("/external")).isNotNull();
        assertThat(inertia.location(new InertiaLocationResult("/external"))).isNotNull();

        assertThat(inertia.redirectSync("/users")).isNotNull();
        assertThat(inertia.redirectSync("/users", true)).isNotNull();
        assertThat(inertia.backSync()).isNotNull();
        assertThat(inertia.backSync("/users")).isNotNull();
        assertThat(inertia.backSync(303, "/users")).isNotNull();
        assertThat(inertia.backSync(303, Map.of("X-Test", "v"))).isNotNull();
        assertThat(inertia.backSync(303, Map.of("X-Test", "v"), "/users")).isNotNull();
    }

    @Test
    void vertxRoutesDelegateToWriter() {
        var rc = mock(RoutingContext.class);
        inertia.renderVertx(rc, "Users", Map.of());
        inertia.renderVertx(rc, "Users");
        inertia.redirectVertx(rc, "/users");
        inertia.redirectVertx(rc, "/users", true);
        inertia.backVertx(rc);
        inertia.backVertx(rc, "/users");
        verify(reactiveWriter, org.mockito.Mockito.atLeastOnce()).write(any(RoutingContext.class), any(Response.class));
    }

    @Test
    void sharedDataAndFlashApiDelegates() {
        inertia.share("k", "v");
        inertia.share(Map.of("k2", "v2"));
        inertia.share(mock(ProvidesInertiaProperties.class));
        inertia.always("k", 1);
        inertia.flash("k", "v");
        inertia.flash(Map.of("k2", "v2"));
        assertThat(inertia.getFlash("k", "d")).isEqualTo("flash");
        assertThat(inertia.pullFlash("k", "d")).isEqualTo("flash");
        assertThat(inertia.getShared()).isNotNull();
        assertThat(inertia.getShared("k", "d")).isEqualTo("shared");
        inertia.flushShared();
        inertia.meta("k", "v");
        inertia.meta(Map.of("k2", "v2"));
        inertia.rescue("k");
        verify(sharedData).set("k", "v");
        verify(sharedData).setAll(Map.of("k2", "v2"));
        verify(flashStore).put("k", "v");
    }

    @Test
    void deferredLiveOptionalAndCacheApiDelegates() {
        java.util.function.Supplier<Uni<Object>> resolver = () -> Uni.createFrom().item((Object) "value");
        inertia.deferred("group", "a", resolver);
        inertia.deferred("b", resolver);
        inertia.deferred("group", "c", resolver, "cache-key");
        inertia.deferred("group", "d", resolver, "cache-key", Duration.ofSeconds(5));
        inertia.optional("e", resolver);
        inertia.optional("f", resolver, "cache-key");
        inertia.optional("g", resolver, "cache-key", Duration.ofSeconds(5));
        inertia.cache("h", resolver);
        inertia.cache("i", Duration.ofSeconds(5), resolver);
        inertia.live("j", resolver, new LivePropListener(
            io.github.diovamny.inertia.core.model.LiveChannel.publicChannel("orders"), "Updated"));
        inertia.live("k", resolver, 1000);
        assertThatThrownBy(() -> inertia.live("bad", resolver, -1))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(inertia.rawJson("{\"a\":1}")).isNotNull();
    }

    @Test
    void onceMergeAndMergePlanDelegates() {
        java.util.function.Supplier<Uni<Object>> resolver = () -> Uni.createFrom().item((Object) "value");
        inertia.once("a", 1);
        inertia.once("b", 2, "custom");
        inertia.once("c", resolver);
        inertia.once("d", resolver, "custom");
        inertia.once("e", resolver, "custom", java.time.Instant.now().plusSeconds(5));
        inertia.shareOnce("f", 3);
        inertia.shareOnce("g", resolver);
        inertia.merge("h", 4);
        inertia.merge("i", 5, true);
        inertia.merge("j", 6, false, "id");
        inertia.prepend("k", 7);
        assertThat(inertia.mergeable("l", 8)).isNotNull();

        var plan = MergePlan.builder("m", 9).append("a").prepend("b").deep("c").matchOn("id").build();
        assertThat(inertia.applyMergePlan(plan)).isEqualTo(9);
        assertThatThrownBy(() -> inertia.applyMergePlan(null))
            .isInstanceOf(IllegalArgumentException.class);
        verify(oncePropRegistry).set("a", 1);
        verify(oncePropRegistry).setLazy("c", resolver);
    }

    @Test
    void scrollHistoryAndVersionApiDelegates() {
        inertia.scroll("a", Map.of("page", 1));
        inertia.scroll("b", 2, Map.of("page", 1));
        inertia.scroll("c", 3, Map.of("page", 1), "wrapper");
        inertia.header("X-Test", "v");
        inertia.header(null, null);
        inertia.headers(Map.of("X-Test2", "v2"));
        inertia.headers(null);
        inertia.shareInstanceProps(new Object());
        inertia.viewData("key", "value");
        inertia.viewData(Map.of("key2", "value2"));
        inertia.viewData(null);
        inertia.encryptHistory(true);
        inertia.clearHistory(true);
        inertia.preserveFragment(true);
        inertia.preserveBigIntegers(true);
        inertia.handleErrorUsing(mock(io.github.diovamny.quarkus.inertia.spi.ErrorMapper.class));
        assertThat(inertia.head()).isNotNull();
        assertThat(inertia.getVersion()).isEqualTo("v1");
        inertia.version("v2");
        inertia.setRootView("Layouts/App");
        inertia.withoutSsr("/admin", "/secret");
        inertia.disableSsr();
        verify(versionProvider).setVersion("v2");
    }
}
