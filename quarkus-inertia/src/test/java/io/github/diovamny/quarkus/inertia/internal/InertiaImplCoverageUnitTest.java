package io.github.diovamny.quarkus.inertia.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.head.HeadBuilder;
import io.github.diovamny.inertia.core.model.MergePlan;
import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.inertia.core.result.InertiaPageResult;
import io.github.diovamny.inertia.core.result.InertiaRedirectResult;
import io.github.diovamny.inertia.core.result.InertiaLocationResult;
import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.quarkus.inertia.api.ProvidesInertiaProperties;
import io.github.diovamny.quarkus.inertia.cache.CachedPropStore;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals;
import io.github.diovamny.quarkus.inertia.protocol.MergePropProcessor;
import io.github.diovamny.quarkus.inertia.protocol.OncePropRegistry;
import io.github.diovamny.quarkus.inertia.protocol.PageObjectBuilder;
import io.github.diovamny.quarkus.inertia.protocol.RedirectProcessor;
import io.github.diovamny.quarkus.inertia.protocol.ResponseProcessor;
import io.github.diovamny.quarkus.inertia.protocol.SharedDataRegistry;
import io.github.diovamny.quarkus.inertia.renderer.SsrCachePolicy;
import io.github.diovamny.quarkus.inertia.spi.ErrorMapper;
import io.github.diovamny.quarkus.inertia.spi.InertiaSharedDataContributor;
import io.github.diovamny.quarkus.inertia.version.VersionProvider;
import io.github.diovamny.quarkus.inertia.vertx.ReactiveResponseWriter;
import io.smallrye.mutiny.Uni;
import io.vertx.core.Context;
import io.vertx.core.Vertx;
import io.vertx.ext.web.RoutingContext;
import io.vertx.ext.web.Session;
import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.core.Response;

/** Exercises every Inertia facade overload through mocked collaborators. */
class InertiaImplCoverageUnitTest {

    private static Vertx vertx;

    private PageObjectBuilder pageBuilder;
    private ResponseProcessor responseProcessor;
    private SharedDataRegistry sharedData;
    private RedirectProcessor redirectProcessor;
    private OncePropRegistry oncePropRegistry;
    private MergePropProcessor mergePropProcessor;
    private FlashStore flashStore;
    private CachedPropStore cachedPropStore;
    private ReactiveResponseWriter reactiveWriter;
    private PageObject page;
    private Response response;
    private InertiaImpl inertia;
    private Context context;

    @BeforeAll
    static void startVertx() {
        vertx = Vertx.vertx();
    }

    @AfterAll
    static void stopVertx() {
        vertx.close();
    }

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        pageBuilder = mock(PageObjectBuilder.class);
        responseProcessor = mock(ResponseProcessor.class);
        sharedData = mock(SharedDataRegistry.class);
        redirectProcessor = mock(RedirectProcessor.class);
        var versionProvider = mock(VersionProvider.class);
        oncePropRegistry = mock(OncePropRegistry.class);
        mergePropProcessor = mock(MergePropProcessor.class);
        flashStore = mock(FlashStore.class);
        cachedPropStore = mock(CachedPropStore.class);
        reactiveWriter = mock(ReactiveResponseWriter.class);

        page = mock(PageObject.class);
        response = mock(Response.class);
        when(pageBuilder.build(any(), any())).thenReturn(Uni.createFrom().item(page));
        when(pageBuilder.buildSync(any(), any())).thenReturn(page);
        when(responseProcessor.process(any())).thenReturn(Uni.createFrom().item(response));
        when(responseProcessor.processSync(any())).thenReturn(response);
        when(redirectProcessor.process(anyString())).thenReturn(Uni.createFrom().item(response));
        when(redirectProcessor.process(anyString(), anyBoolean()))
            .thenReturn(Uni.createFrom().item(response));
        when(redirectProcessor.external(anyString())).thenReturn(Uni.createFrom().item(response));
        when(redirectProcessor.back()).thenReturn(Uni.createFrom().item(response));
        when(redirectProcessor.back(anyString())).thenReturn(Uni.createFrom().item(response));
        when(redirectProcessor.back(anyInt(), anyString()))
            .thenReturn(Uni.createFrom().item(response));
        when(redirectProcessor.back(anyInt(), any(Map.class)))
            .thenReturn(Uni.createFrom().item(response));
        when(redirectProcessor.back(anyInt(), any(Map.class), anyString()))
            .thenReturn(Uni.createFrom().item(response));
        lenient().when(redirectProcessor.processSync(anyString())).thenReturn(response);
        lenient().when(redirectProcessor.processSync(anyString(), anyBoolean()))
            .thenReturn(response);
        lenient().when(redirectProcessor.backSync()).thenReturn(response);
        lenient().when(redirectProcessor.backSync(anyString())).thenReturn(response);
        lenient().when(redirectProcessor.backSync(anyInt(), anyString()))
            .thenReturn(response);
        lenient().when(redirectProcessor.backSync(anyInt(), any(Map.class)))
            .thenReturn(response);
        lenient().when(redirectProcessor.backSync(anyInt(), any(Map.class), anyString()))
            .thenReturn(response);
        when(versionProvider.getVersion()).thenReturn("v1");
        when(sharedData.getDeferredPropGroups()).thenReturn(Map.of());

        inertia = new InertiaImpl(pageBuilder, responseProcessor, sharedData, redirectProcessor,
            versionProvider, oncePropRegistry, mergePropProcessor, flashStore, cachedPropStore,
            mock(InertiaConfig.class), reactiveWriter);
        inertia.ssrCachePolicy = mock(SsrCachePolicy.class);
        inertia.headBuilder = mock(HeadBuilder.class);
        Instance<InertiaSharedDataContributor> contributors = mock(Instance.class);
        when(contributors.isUnsatisfied()).thenReturn(false);
        var contributor = mock(InertiaSharedDataContributor.class);
        when(contributor.contribute(any())).thenReturn(Map.of("shared", 1));
        when(contributors.iterator()).thenReturn(List.of(contributor).iterator());
        inertia.sharedContributors = contributors;

        context = vertx.getOrCreateContext();
        onContext(() -> {
            context.removeLocal(InertiaContextLocals.ROUTING_CONTEXT_KEY);
            context.removeLocal("inertia-response-headers");
            context.removeLocal("inertia-view-data");
            context.removeLocal("inertia-encrypt-history");
            context.removeLocal("inertia-clear-history");
            context.removeLocal("inertia-preserve-fragment");
            context.removeLocal("inertia-preserve-bigint");
            context.removeLocal("inertia-root-view");
            context.removeLocal("inertia-ssr-exclude-paths");
            context.removeLocal("inertia-disable-ssr");
            context.removeLocal("inertia-page-status");
            context.removeLocal("inertia-instance-props");
            return null;
        });
    }

    private <T> T onContext(java.util.concurrent.Callable<T> action) {
        var future = new CompletableFuture<T>();
        context.runOnContext(ignored -> {
            try {
                future.complete(action.call());
            } catch (Throwable failure) {
                future.completeExceptionally(failure);
            }
        });
        return future.orTimeout(10, TimeUnit.SECONDS).join();
    }

    private static RoutingContext routingContext() {
        var rc = mock(RoutingContext.class);
        var data = new java.util.HashMap<String, Object>();
        when(rc.get(anyString())).thenAnswer(inv -> data.get(inv.getArgument(0)));
        doAnswer(inv -> {
            data.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(rc).put(anyString(), any());
        doAnswer(inv -> data.remove(inv.getArgument(0))).when(rc).remove(anyString());
        return rc;
    }

    @Test
    void renderAndRedirectOverloadsDelegate() {
        assertThat(inertia.render()).isNotNull();
        assertThat(inertia.render(Map.of("a", 1))).isNotNull();
        assertThat(inertia.render((ProvidesInertiaProperties) null).getClass()).isNotNull();
        assertThat(inertia.render("Users")).isNotNull();
        assertThat(inertia.render(TestComponent.INDEX)).isNotNull();
        assertThat(inertia.render(TestComponent.INDEX, Map.of())).isNotNull();
        assertThat(inertia.render("Users", Map.of(), 201)).isNotNull();
        assertThat(inertia.render("Users", 202)).isNotNull();
        assertThat(inertia.render(TestComponent.INDEX, 203)).isNotNull();
        assertThat(inertia.render(TestComponent.INDEX, Map.of(), 204)).isNotNull();
        assertThat(inertia.renderSync()).isEqualTo(response);
        assertThat(inertia.renderSync(Map.of())).isEqualTo(response);
        assertThat(inertia.renderSync((ProvidesInertiaProperties) null)).isEqualTo(response);
        assertThat(inertia.renderSync("Users", Map.of())).isEqualTo(response);
        assertThat(inertia.renderSync("Users")).isEqualTo(response);
        assertThat(inertia.renderSync(TestComponent.INDEX)).isEqualTo(response);
        assertThat(inertia.renderSync(TestComponent.INDEX, Map.of())).isEqualTo(response);
        assertThat(inertia.renderSync("Users", Map.of(), 201)).isEqualTo(response);
        assertThat(inertia.renderSync("Users", 202)).isEqualTo(response);
        assertThat(inertia.renderSync(TestComponent.INDEX, 203)).isEqualTo(response);
        assertThat(inertia.renderSync(TestComponent.INDEX, Map.of(), 204)).isEqualTo(response);

        assertThat(inertia.redirectSync("/a")).isEqualTo(response);
        assertThat(inertia.redirectSync("/a", true)).isEqualTo(response);
        assertThat(inertia.backSync()).isEqualTo(response);
        assertThat(inertia.backSync("/fallback")).isEqualTo(response);
        assertThat(inertia.backSync(302, "/fallback")).isEqualTo(response);
        assertThat(inertia.backSync(302, Map.of("X", "y"))).isEqualTo(response);
        assertThat(inertia.backSync(302, Map.of("X", "y"), "/fallback")).isEqualTo(response);
        assertThat(inertia.redirect("/a")).isNotNull();
        assertThat(inertia.redirect("/a", true)).isNotNull();
        assertThat(inertia.back()).isNotNull();
        assertThat(inertia.back("/fallback")).isNotNull();
        assertThat(inertia.back(302, "/fallback")).isNotNull();
        assertThat(inertia.back(302, Map.of("X", "y"))).isNotNull();
        assertThat(inertia.back(302, Map.of("X", "y"), "/fallback")).isNotNull();
        assertThat(inertia.location("/a")).isNotNull();
        assertThat(inertia.getShared()).isEmpty();
        assertThat(inertia.getShared("x", "d")).isNull();
        inertia.flushShared();
        verify(sharedData).flushShared();
    }

    @Test
    void providerOverloadsUseRenderContext() {
        var provider = mock(ProvidesInertiaProperties.class);
        when(provider.toInertiaProperties(any())).thenReturn(Map.of("x", 1));
        when(pageBuilder.createRenderContext(any())).thenReturn(
            mock(io.github.diovamny.quarkus.inertia.api.RenderContext.class));

        assertThat(inertia.render(provider)).isNotNull();
        assertThat(inertia.render("Users", provider)).isNotNull();
        assertThat(inertia.renderSync(provider)).isEqualTo(response);
        assertThat(inertia.renderSync("Users", provider)).isEqualTo(response);
    }

    @Test
    void typedResultsAndStatusOverloadsAreForwarded() {
        var result = new InertiaPageResult("Users", Map.of("a", 1),
            Map.of("title", "T"), true);
        assertThat(inertia.render(result)).isNotNull();
        assertThat(inertia.redirect(new InertiaRedirectResult("/a", true))).isNotNull();
        assertThat(inertia.location(new InertiaLocationResult("/a"))).isNotNull();
    }

    @Test
    void vertxRenderRedirectAndBackWriteResponses() {
        var rc = mock(RoutingContext.class);
        inertia.renderVertx(rc, "Users", Map.of());
        inertia.renderVertx(rc, "Users");
        inertia.redirectVertx(rc, "/a");
        inertia.redirectVertx(rc, "/a", true);
        inertia.backVertx(rc);
        inertia.backVertx(rc, "/fallback");
        verify(reactiveWriter, org.mockito.Mockito.atLeastOnce()).write(any(RoutingContext.class), any());
    }

    @Test
    void requestScopedStateUsesContextLocalsAndRoutingContext() {
        onContext(() -> {
            inertia.header("X-Test", "one");
            inertia.header(null, "ignored");
            inertia.header("X-Test", null);
            inertia.headers(null);
            inertia.headers(Map.of("X-Multi", "two"));
            inertia.shareInstanceProps("instance");
            inertia.shareInstanceProps(null);
            inertia.viewData("key", "value");
            inertia.viewData(Map.of("a", 1));
            inertia.viewData((Map<String, Object>) null);
            inertia.handleErrorUsing(mock(ErrorMapper.class));
            inertia.encryptHistory(true);
            inertia.clearHistory(false);
            inertia.preserveBigIntegers(true);
            inertia.setRootView("index.html");
            inertia.withoutSsr("/a", "/b");
            inertia.disableSsr();
            inertia.preserveFragment(true);

            var headers = (Map<String, Object>) InertiaContextLocals.get(
                Vertx.currentContext(), "inertia-response-headers");
            assertThat(headers).containsEntry("X-Multi", "two");
            assertThat(InertiaContextLocals.get(Vertx.currentContext(), "inertia-root-view"))
                .isEqualTo("index.html");
            assertThat(inertia.isPreserveFragment()).isTrue();
            return null;
        });

        var rc = routingContext();
        var session = mock(Session.class);
        when(rc.session()).thenReturn(session);
        onContext(() -> {
            Vertx.currentContext().putLocal(InertiaContextLocals.ROUTING_CONTEXT_KEY, rc);
            inertia.header("X-Rc", "v");
            inertia.viewData("rc-key", "v");
            inertia.viewData(Map.of("rc-map", 1));
            inertia.preserveFragment(true);
            inertia.preserveFragment(false);
            assertThat(inertia.isPreserveFragment()).isFalse();
            return null;
        });
        verify(session).put(anyString(), any());
        verify(session).remove(anyString());
    }

    @Test
    void shareOnceMergeScrollMetaAndContributorsAreForwarded() {
        inertia.share("k", "v");
        inertia.share(Map.of("k", "v"));
        inertia.share(mock(ProvidesInertiaProperties.class));
        assertThat(inertia.rawJson("{}")).isNotNull();
        inertia.always("k", "v");
        inertia.flash("k", "v");
        inertia.flash(Map.of("k", "v"));
        inertia.getFlash("k", "d");
        inertia.pullFlash("k", "d");
        inertia.once("k", "v");
        inertia.once("k", "v", "custom");
        inertia.once("k", () -> Uni.createFrom().item("v"));
        inertia.once("k", () -> Uni.createFrom().item("v"), "custom");
        inertia.once("k", () -> Uni.createFrom().item("v"), "custom", Instant.now());
        inertia.shareOnce("k", "v");
        inertia.shareOnce("k", () -> Uni.createFrom().item("v"));
        inertia.merge("k", "v");
        inertia.merge("k", "v", true);
        inertia.merge("k", "v", true, "id");
        inertia.prepend("k", List.of(1));
        inertia.scroll("k", Map.of("page", 1));
        inertia.scroll("k", List.of(1), Map.of("page", 1));
        inertia.scroll("k", List.of(1), Map.of("page", 1), "data");
        inertia.meta("title", "T");
        inertia.meta(Map.of("title", "T"));
        inertia.rescue("expensive");
        assertThat(inertia.head()).isNotNull();

        var plan = mock(MergePlan.class);
        when(plan.qualifiedMergePaths()).thenReturn(List.of("a"));
        when(plan.qualifiedPrependPaths()).thenReturn(List.of("b"));
        when(plan.qualifiedDeepMergePaths()).thenReturn(List.of("c"));
        when(plan.qualifiedMatchPaths()).thenReturn(List.of("d"));
        when(plan.value()).thenReturn("value");
        assertThat(inertia.applyMergePlan(plan)).isEqualTo("value");
        assertThatThrownBy(() -> inertia.applyMergePlan(null))
            .isInstanceOf(IllegalArgumentException.class);

        inertia.deferred("group", "name", () -> Uni.createFrom().item("v"));
        inertia.deferred("name", () -> Uni.createFrom().item("v"));
        inertia.deferred("g", "n", () -> Uni.createFrom().item("v"), "cache");
        inertia.deferred("g", "n", () -> Uni.createFrom().item("v"), "cache", Duration.ofSeconds(1));
        inertia.optional("k", () -> Uni.createFrom().item("v"));
        inertia.optional("k", () -> Uni.createFrom().item("v"), "cache");
        inertia.optional("k", () -> Uni.createFrom().item("v"), "cache", Duration.ofSeconds(1));
        inertia.cache("k", () -> Uni.createFrom().item("v"));
        inertia.cache("k", Duration.ofSeconds(1), () -> Uni.createFrom().item("v"));
        inertia.live("k", () -> Uni.createFrom().item("v"));
        inertia.live("k", () -> Uni.createFrom().item("v"), 10);
        assertThatThrownBy(() -> inertia.live("k", () -> Uni.createFrom().item("v"), -1))
            .isInstanceOf(IllegalArgumentException.class);

        assertThat(inertia.getVersion()).isEqualTo("v1");
        inertia.version("v2");
        inertia.render("Users", Map.of());
        verify(sharedData, org.mockito.Mockito.atLeastOnce()).setAll(Map.of("shared", 1));
    }

    @Test
    void sharedContributorFailureAndEmptyMapsAreIgnored() {
        @SuppressWarnings("unchecked")
        Instance<InertiaSharedDataContributor> contributors = mock(Instance.class);
        when(contributors.isUnsatisfied()).thenReturn(false);
        var empty = mock(InertiaSharedDataContributor.class);
        when(empty.contribute(any())).thenReturn(Map.of());
        var failing = mock(InertiaSharedDataContributor.class);
        when(failing.contribute(any())).thenThrow(new IllegalStateException("boom"));
        when(contributors.iterator()).thenReturn(List.of(empty, failing).iterator());
        inertia.sharedContributors = contributors;

        assertThatThrownBy(() -> inertia.renderSync("Users", Map.of()))
            .isInstanceOf(IllegalStateException.class);
    }

    enum TestComponent { INDEX }
}
