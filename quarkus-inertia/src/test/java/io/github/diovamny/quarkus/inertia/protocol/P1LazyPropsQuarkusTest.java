package io.github.diovamny.quarkus.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.subscription.Cancellable;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.version.VersionProvider;

/** P1-2: lazy Supplier props, dot-paths, matching partials, reactive guarantees, sharedProps. */
class P1LazyPropsQuarkusTest {

    private PageObjectBuilder builder;
    private SharedDataRegistry sharedData;
    private HttpServerRequest httpRequest;

    @BeforeEach
    void setUp() {
        sharedData = new SharedDataRegistry();

        var versionProvider = mock(VersionProvider.class);
        when(versionProvider.getVersion()).thenReturn("1.0.0");

        var flashStore = mock(FlashStore.class);
        when(flashStore.hasData()).thenReturn(false);

        var config = mock(InertiaConfig.class);
        when(config.encryptHistory()).thenReturn(false);
        when(config.camelizeProps()).thenReturn(false);
        when(config.alwaysIncludeErrors()).thenReturn(false);

        var routingContext = mock(RoutingContext.class);
        httpRequest = mock(HttpServerRequest.class);
        when(routingContext.request()).thenReturn(httpRequest);

        var currentVertxRequest = mock(CurrentVertxRequest.class);
        when(currentVertxRequest.getCurrent()).thenReturn(routingContext);

        builder = new PageObjectBuilder(
            sharedData,
            versionProvider,
            new PartialReloadProcessor(),
            new OncePropRegistry(),
            new MergePropProcessor(),
            flashStore,
            currentVertxRequest,
            config);
    }

    private void matchingPartial(String component, String data, String except) {
        when(httpRequest.getHeader("X-Inertia-Partial-Component")).thenReturn(component);
        when(httpRequest.getHeader("X-Inertia-Partial-Data")).thenReturn(data);
        when(httpRequest.getHeader("X-Inertia-Partial-Except")).thenReturn(except);
    }

    private static Supplier<Uni<Object>> counterSupplier(AtomicInteger calls, Object value) {
        return () -> { calls.incrementAndGet(); return Uni.createFrom().item(value); };
    }

    // ---------- component matching ----------

    @Test
    void matchingPartialRequiresRealComponentMatch() {
        var calls = new AtomicInteger();
        matchingPartial("OtherComponent", "extra", null);   // partial targets another component
        var page = builder.build("Dashboard", Map.of("extra", counterSupplier(calls, "x")), true).await().indefinitely();

        // component mismatch => full navigation; extra is evaluated, no only/except filtering
        assertThat(calls).hasValue(1);
        assertThat(page.props()).containsEntry("extra", "x");
    }

    @Test
    void matchingPartialComponentFiltersSelectedKeys() {
        var callsExtra = new AtomicInteger();
        var callsOther = new AtomicInteger();
        matchingPartial("Dashboard", "extra", null);
        var props = new LinkedHashMap<String, Object>();
        props.put("extra", counterSupplier(callsExtra, "x"));
        props.put("other", counterSupplier(callsOther, "o"));

        var page = builder.build("Dashboard", props, true).await().indefinitely();

        assertThat(callsExtra).hasValue(1);
        assertThat(callsOther).hasValue(0);   // pruned before invoking Supplier
        assertThat(page.props()).containsEntry("extra", "x").doesNotContainKey("other");
    }

    @Test
    void matchingPartialWithoutOnlyOrExceptEvaluatesAllEligible() {
        var calls = new AtomicInteger();
        matchingPartial("Dashboard", null, null);
        var props = new LinkedHashMap<String, Object>();
        props.put("a", counterSupplier(calls, "a"));
        props.put("b", counterSupplier(calls, "b"));

        var page = builder.build("Dashboard", props, true).await().indefinitely();

        assertThat(calls).hasValue(2);
        assertThat(page.props()).containsEntry("a", "a").containsEntry("b", "b");
    }

    @Test
    void matchingPartialExceptExcludesKey() {
        var calls = new AtomicInteger();
        matchingPartial("Dashboard", null, "extra");
        var page = builder.build("Dashboard", Map.of("extra", counterSupplier(calls, "x")), true).await().indefinitely();

        assertThat(calls).hasValue(0);   // excluded before invoking Supplier
        assertThat(page.props()).doesNotContainKey("extra");
    }

    @Test
    void matchingPartialExceptWinsOverOnly() {
        var calls = new AtomicInteger();
        matchingPartial("Dashboard", "extra", "extra");
        var page = builder.build("Dashboard", Map.of("extra", counterSupplier(calls, "x")), true).await().indefinitely();

        assertThat(calls).hasValue(0);
        assertThat(page.props()).doesNotContainKey("extra");
    }

    @Test
    void matchingPartialOnlySelectingOtherDoesNotInvokeSupplier() {
        var calls = new AtomicInteger();
        matchingPartial("Dashboard", "other", null);
        var page = builder.build("Dashboard", Map.of("extra", counterSupplier(calls, "x")), true).await().indefinitely();

        assertThat(calls).hasValue(0);
        assertThat(page.props()).doesNotContainKey("extra");
    }

    // ---------- dot-path root keys ----------

    @Test
    void nestedDotPathSelectsRootKeyAndFiltersNested() {
        var calls = new AtomicInteger();
        matchingPartial("Dashboard", "auth.user", null);
        Object auth = (Supplier<Uni<Object>>) () -> {
            calls.incrementAndGet();
            return Uni.createFrom().item(Map.of("user", "u", "admin", "a"));
        };
        var page = builder.build("Dashboard", Map.of("auth", auth), true).await().indefinitely();

        assertThat(calls).hasValue(1);   // `auth.user` selected root key `auth`
        @SuppressWarnings("unchecked")
        var authProps = (Map<String, Object>) page.props().get("auth");
        assertThat(authProps).containsEntry("user", "u").doesNotContainKey("admin");
    }

    // ---------- no raw Supplier left; single subscription; errors; cancellation; order ----------

    @Test
    void noSupplierInstancesRemainInOutput_fullVisit() {
        var props = new LinkedHashMap<String, Object>();
        props.put("a", counterSupplier(new AtomicInteger(), "a"));
        props.put("nested", Map.of("x", 1));
        var page = builder.build("Dashboard", props, false).await().indefinitely();
        assertThat(page.props().values()).noneMatch(v -> v instanceof Supplier);
    }

    @Test
    void noSupplierInstancesRemainInOutput_matchingPartial() {
        var props = new LinkedHashMap<String, Object>();
        props.put("a", counterSupplier(new AtomicInteger(), "a"));
        props.put("b", counterSupplier(new AtomicInteger(), "b"));
        matchingPartial("Dashboard", "a", null);
        var page = builder.build("Dashboard", props, true).await().indefinitely();
        assertThat(page.props().values()).noneMatch(v -> v instanceof Supplier);
    }

    @Test
    void eachUniIsSubscribedExactlyOnce() {
        var subscriptions = new AtomicInteger();
        var emissions = new AtomicInteger();
        Supplier<Uni<Object>> supplier = () -> Uni.createFrom().deferred(() -> {
            subscriptions.incrementAndGet();   // called when Uni is created... see emissions for subscription
            return Uni.createFrom().item("x");
        });
        // `Uni.createFrom().deferred` runs at subscription. We need count subscriptions to upstream.
        var upstreamSubscriptions = new AtomicInteger();
        Supplier<Uni<Object>> counting = () -> Uni.createFrom().deferred(() -> {
                upstreamSubscriptions.incrementAndGet();
                emissions.incrementAndGet();
                return Uni.createFrom().item("x");
            });
        var page = builder.build("Dashboard", Map.of("k", counting), false).await().indefinitely();
        assertThat(page.props()).containsEntry("k", "x");
        assertThat(upstreamSubscriptions).hasValue(1);   // single subscription
        assertThat(subscriptions).hasValue(0);           // (construction counter unused)
        assertThat(emissions).hasValue(1);
    }

    @Test
    void failurePropagation() {
        var boom = new IllegalStateException("boom");
        Supplier<Uni<Object>> failing = () -> Uni.createFrom().failure(boom);
        var render = builder.build("Dashboard", Map.of("k", failing), false);

        var thrown = org.junit.jupiter.api.Assertions.assertThrows(Exception.class,
            () -> render.await().indefinitely());
        // Find boom anywhere in cause chain
        Throwable t = thrown;
        boolean foundBoom = false;
        while (t != null) {
            if (t == boom || boom.getMessage().equals(t.getMessage())) { foundBoom = true; break; }
            t = t.getCause();
        }
        assertThat(foundBoom).isTrue();
    }

    @Test
    void cancellationPropagates() {
        var cancelled = new AtomicBoolean();
        Supplier<Uni<Object>> never = () -> Uni.<Object>createFrom().nothing()
            .onCancellation().invoke(() -> cancelled.set(true));
        var render = builder.build("Dashboard", Map.of("k", never), false);

        var completed = new AtomicBoolean();
        var failed = new AtomicBoolean();
        Cancellable cancellable = render.subscribe().with(item -> completed.set(true), failure -> failed.set(true));
        cancellable.cancel();

        assertThat(cancelled).isTrue();
        assertThat(completed).isFalse();
    }

    @Test
    void resolutionOrderIsDeterministicInsertionOrder() {
        var order = new ArrayList<String>();
        var props = new LinkedHashMap<String, Object>();
        props.put("a", (Supplier<Uni<Object>>) () -> Uni.createFrom().deferred(() -> { order.add("a"); return Uni.createFrom().item(1); }));
        props.put("b", (Supplier<Uni<Object>>) () -> Uni.createFrom().deferred(() -> { order.add("b"); return Uni.createFrom().item(2); }));
        props.put("c", (Supplier<Uni<Object>>) () -> Uni.createFrom().deferred(() -> { order.add("c"); return Uni.createFrom().item(3); }));

        var page = builder.build("Dashboard", props, false).await().indefinitely();

        assertThat(order).containsExactly("a", "b", "c");   // `a` completes before `b` is invoked
        assertThat(page.props()).containsEntry("a", 1).containsEntry("b", 2).containsEntry("c", 3);
    }

    // ---------- shared props separation ----------

    @Test
    void pageLocalMergeDoesNotContaminateSharedProps() {
        sharedData.merge("merged", List.of(1), false);
        sharedData.merge("deep", List.of(1), true, "id");
        // prepend is an InertiaImpl call; test registry-level `merge` here.
        // `always` is tested in renderVertx/unit tests; registry `setPageLocal`:
        sharedData.setPageLocal("localOnly", 1);

        var page = builder.build("Dashboard", Map.of(), false).await().indefinitely();

        var shared = page.sharedProps() == null ? List.<String>of() : page.sharedProps();
        assertThat(shared).doesNotContain("merged", "deep", "localOnly");
    }

    @Test
    void sharedRegistrationContaminatesSharedProps_positiveControl() {
        sharedData.set("realShared", 1);
        sharedData.setAll(Map.of("bulkShared", 2));
        sharedData.addSharedKeys(List.of("providerShared"));

        var page = builder.build("Dashboard", Map.of(), false).await().indefinitely();

        assertThat(page.sharedProps()).contains("realShared", "bulkShared", "providerShared");
    }

    @Test
    void sharedProvidersRegisterContributedKeys_endToEnd() {
        sharedData.addSharedProvider(ctx -> Map.of("providerShared", 1));

        var page = builder.build("Dashboard", Map.of(), false).await().indefinitely();

        assertThat(page.sharedProps()).contains("providerShared");
        assertThat(page.props()).containsEntry("providerShared", 1);
    }
}
