package io.github.diovamny.spring.inertia.integration;

import java.util.List;
import java.util.Map;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.diovamny.inertia.core.model.LiveChannel;
import io.github.diovamny.inertia.core.model.LivePropListener;
import io.github.diovamny.spring.inertia.api.Inertia;
import io.github.diovamny.spring.inertia.api.Inertia.MergeRule;
import io.github.diovamny.spring.inertia.internal.InertiaRequestContext;

@RestController
public class TestController {

    static int deferredHeavyResolved;
    static int liveOrderResolved;
    static int liveDeferredResolved;

    /** H10: counts how often the expensive once-prop supplier actually ran. */
    static int onceLazyResolved;

    /** A01: events published by {@link #livePublish}, captured per action. */
    static final java.util.List<io.github.diovamny.inertia.core.model.LivePropEvent>
        publishedEvents = new java.util.concurrent.CopyOnWriteArrayList<>();

    private final Inertia inertia;

    /** Optional; absent in unit-test-only wiring of this controller. */
    private final io.github.diovamny.inertia.core.spi.LivePropPublisher livePropPublisher;

    public TestController(Inertia inertia,
            io.github.diovamny.inertia.core.spi.LivePropPublisher livePropPublisher) {
        this.inertia = inertia;
        this.livePropPublisher = livePropPublisher;
    }

    @GetMapping("/dashboard")
    public Object dashboard() {
        return inertia.render("Dashboard",
            Map.of("title", "Home", "users", List.of("a", "b")));
    }

    @GetMapping("/deferred")
    public Object deferred() {
        inertia.deferred("slow", "data", () -> "lazy-value");
        return inertia.render("DeferredPage", Map.of("title", "t"));
    }

    @GetMapping("/optional")
    public Object optional() {
        return inertia.render("OptionalPage", Map.of(
            "section1", inertia.optional("section1", () -> "one"),
            "section2", inertia.optional("section2", () -> "two")));
    }

    @GetMapping("/deferred-filter")
    public Object deferredFilter() {
        inertia.deferred("slow", "slow", () -> "slow-value");
        inertia.deferred("heavy", "heavy", () -> {
            deferredHeavyResolved++;
            return "heavy-value";
        });
        return inertia.render("DeferredPage", Map.of("title", "t"));
    }

    @GetMapping("/deferred-rescue")
    public Object deferredRescue(@RequestHeader(value = "X-Force-Success", defaultValue = "false") String forceSuccess) {
        inertia.deferred("flaky", "flakyReport", () -> {
            if (!Boolean.parseBoolean(forceSuccess)) {
                throw new IllegalStateException("boom");
            }
            return "ok";
        });
        inertia.rescue("flakyReport");
        return inertia.render("DeferredPage", Map.of("title", "t"));
    }

    /**
     * A02.2: successive pages with a repeated identity. The client merges by
     * {@code id}, so an item that appears again updates in place instead of
     * duplicating an entry.
     */
    @GetMapping("/scroll-append")
    public Object scrollAppend(
            @RequestParam(value = "page", defaultValue = "1") int page) {
        var items = page >= 2
            ? List.of(Map.of("id", 2, "name", "b"), Map.of("id", 3, "name", "c"))
            : List.of(Map.of("id", 1, "name", "a"), Map.of("id", 2, "name", "b"));
        inertia.scroll("contacts", Map.of("data", items),
            Map.of("pageName", "page", "nextPage", String.valueOf(page + 1),
                "currentPage", page, "matchOn", "id"));
        return inertia.render("ScrollPage", Map.of("title", "t"));
    }

    /**
     * A02.3: the reset page. When the client asks for a reset
     * ({@code X-Inertia-Reset}) the server flags it and drops the merge
     * labels, so the client replaces the whole list instead of merging it
     * with the stale cached value.
     */
    @GetMapping("/scroll-reset")
    public Object scrollReset() {
        inertia.scroll("contacts", Map.of("data", List.of(Map.of("id", 10, "name", "fresh"))),
            Map.of("pageName", "page", "nextPage", "2", "currentPage", 1, "matchOn", "id"));
        return inertia.render("ScrollPage", Map.of("title", "t"));
    }

    /**
     * A02: append + prepend + deep-merge + matchOn declared together through
     * the fluent {@code mergeable(...)} builder on one prop.
     */
    @GetMapping("/merge-plan")
    public Object mergePlan() {
        var posts = Map.of("data", List.of(Map.of("id", 1, "title", "a")),
            "pinned", List.of(Map.of("id", 99, "title", "pinned")),
            "meta", Map.of("total", 1, "label", "x"));
        // value() registers the plan and returns the prop value (A02).
        var merged = inertia.mergeable("posts", posts)
            .append("data")
            .prepend("pinned")
            .deep("meta")
            .matchOn("data.id", "pinned.id")
            .value();
        return inertia.render("MergePlanPage", Map.of("title", "t", "posts", merged));
    }

    @GetMapping("/scroll")
    public Object scroll() {
        inertia.scroll("contacts",
            Map.of("data", List.of(Map.of("id", 1))),
            Map.of("pageName", "cursor", "nextPage", "abc", "currentPage", 1, "matchOn", "id"));
        return inertia.render("ScrollPage", Map.of("title", "t"));
    }

    @GetMapping("/once-custom")
    public Object onceCustom() {
        return inertia.render("OncePage",
            Map.of("aliased", inertia.once("aliased", "v", "shared-key")));
    }

    @GetMapping("/preserve-fragment")
    public Object preserveFragment() {
        inertia.preserveFragment(true);
        return inertia.render("FragmentPage", Map.of("title", "t"));
    }

    @GetMapping("/preserve-redirect")
    public Object preserveRedirect() {
        inertia.preserveFragment(true);
        return inertia.redirect("/flash");
    }

    @GetMapping("/merge-match")
    public Object mergeMatch() {
        inertia.merge("contacts", List.of(Map.of("id", 1)), MergeRule.MERGE, "id");
        return inertia.render("MergePage", Map.of("title", "t"));
    }

    @GetMapping("/shared")
    public Object shared() {
        inertia.share("appName", "MyApp");
        inertia.always("csrf", "token123");
        return inertia.render("SharedPage", Map.of("extra", "e"));
    }

    @GetMapping("/once")
    public Object once() {
        return inertia.render("OncePage", Map.of("notice", inertia.once("notice", "Hello")));
    }

    /**
     * H10: a once prop backed by a lazy {@link Supplier}. The client counting
     * proves the supplier is not invoked when the tracking key is already
     * known ({@code X-Inertia-Except-Once-Props}).
     */
    @GetMapping("/once-lazy")
    public Object onceLazy() {
        return inertia.render("OncePage", Map.of("counter",
            inertia.once("counter", (java.util.function.Supplier<Object>) () -> {
                onceLazyResolved++;
                return "once-value";
            })));
    }

    @GetMapping("/flash")
    public Object flash() {
        return inertia.render("FlashPage", Map.of());
    }

    /** H02.1: a page declaration wins over a shared value with the same key. */
    @GetMapping("/shared-title")
    public Object sharedTitle() {
        inertia.share("title", "General");
        return inertia.render("SharedTitlePage", Map.of("title", "Pedidos"));
    }

    /** H06.5: a server without an asset version tracks nothing. */
@GetMapping("/unversioned")
public Object unversioned() {
    inertia.setVersion(null);
    return inertia.render("UnversionedPage", Map.of());
}

/** H08: empty errors must survive a partial reload of another prop. */
@GetMapping("/h08")
    public Object emptyErrors() {
        return inertia.render("H08Page", Map.of("other", "value"));
    }

    @GetMapping("/goto")
    public Object gotoUrl() {
        return inertia.redirect("/flash", true);
    }

    @PostMapping("/submit")
    public Object submit() {
        return inertia.redirect("/flash").with("message", "Saved");
    }

    /** A04.1: several messages so a single one can be forgotten. */
    @PostMapping("/flash-many")
    public Object flashMany() {
        return inertia.redirect("/flash")
            .with("one", "primero")
            .with("two", "segundo")
            .with("three", "tercero");
    }

    /**
     * A04.1: forget the named flash values and then render, so the remaining
     * ones are delivered exactly once.
     */
    @GetMapping("/flash-forget")
    public Object flashForget(@RequestParam(value = "keys", required = false) String[] keys) {
        if (keys != null) {
            inertia.forgetFlashed(keys);
        }
        return inertia.render("FlashPage", Map.of());
    }

    @GetMapping("/concurrent-echo")
    public Object concurrentEcho(
            @RequestHeader(value = "X-Echo", defaultValue = "") String echo) {
        return inertia.render("Echo", Map.of("a", "A-" + echo, "b", "B-" + echo));
    }

    @GetMapping("/render-flash")
    public Object renderFlash() {
        return ((io.github.diovamny.spring.inertia.api.InertiaRender) inertia.render("FlashPage", Map.of())).flash("message", "Chained");
    }

    @GetMapping("/headed")
    public Object headed() {
        inertia.head().title("Hi").meta("description", "d").canonical("https://example.com/h");
        return inertia.render("HeadPage", Map.of());
    }

    @PostMapping("/form")
    public Object form(@Valid @RequestBody UserForm form) {
        return inertia.redirect("/flash");
    }

    @GetMapping("/html")
    public Object html() {
        return inertia.render("Dashboard", Map.of("title", "Home"));
    }

    public record UserForm(@NotBlank String name, @Email String email) {
    }

    @GetMapping("/redirect-to")
    public Object redirectTo(@RequestParam("url") String url) {
        return inertia.redirect(url);
    }

    @GetMapping("/big-page")
    public Object bigPage() {
        return inertia.render("BigPage", Map.of("bulk", "x".repeat(100_000)));
    }

    @GetMapping("/bigint-default")
    public Object bigintDefault() {
        return inertia.render("BigIntPage", Map.of("id", Long.MAX_VALUE, "safe", 42L));
    }

    @GetMapping("/bigint-facade")
    public Object bigintFacade() {
        inertia.preserveBigIntegers(true);
        return inertia.render("BigIntPage", Map.of("id", Long.MAX_VALUE, "safe", 42L));
    }

    @GetMapping("/bigint-fluent")
    public Object bigintFluent() {
        return ((io.github.diovamny.spring.inertia.api.InertiaRender) inertia.render(
            "BigIntPage", Map.of("id", Long.MAX_VALUE, "safe", 42L))).preserveBigIntegers();
    }

    /**
     * A02.1: exact digits across the JavaScript-safe boundary (positive and
     * negative), in a list, in nested maps and in flash data.
     */
    @GetMapping("/bigint-boundaries")
    public Object bigintBoundaries() {
        // Flash first: a chained flash after render() targets the NEXT page.
        inertia.flash("totalRow", 9_007_199_254_740_993L);
        // Opt in before rendering so both the JSON visit and the initial HTML
        // document carry the marker wire.
        inertia.preserveBigIntegers(true);
        var props = new java.util.LinkedHashMap<String, Object>();
        props.put("maxSafe", 9_007_199_254_740_991L);            // 2^53 - 1
        props.put("boundary", 9_007_199_254_740_992L);           // 2^53
        props.put("aboveBoundary", 9_007_199_254_740_993L);      // 2^53 + 1
        props.put("longMax", Long.MAX_VALUE);
        props.put("minSafe", -9_007_199_254_740_991L);           // -(2^53 - 1)
        props.put("minBoundary", -9_007_199_254_740_992L);       // -(2^53)
        props.put("belowMinBoundary", -9_007_199_254_740_993L);  // -(2^53 + 1)
        props.put("safe", 42L);
        props.put("list", List.of(1L, 9_007_199_254_740_992L,
            -9_007_199_254_740_993L));
        props.put("nested", Map.of("total", 9_007_199_254_740_993L, "label", "x"));
        props.put("huge", java.math.BigInteger.TEN.pow(30));
        return inertia.render("BigIntPage", props);
    }

    @GetMapping("/bigint-optout")
    public Object bigintOptOut() {
        inertia.preserveBigIntegers(false);
        return inertia.render("BigIntPage", Map.of("id", Long.MAX_VALUE, "safe", 42L));
    }

    @GetMapping("/jpa-guardrail")
    public Object jpaGuardrail() {
        return inertia.render("JpaGuardPage", Map.of(
            "users", new JpaGuardrailTestConfig.RawUserEntity()));
    }

    @GetMapping("/jpa-guardrail-deferred")
    public Object jpaGuardrailDeferred() {
        return ((io.github.diovamny.spring.inertia.api.InertiaRender)
            inertia.render("JpaGuardPage", Map.of("safe", "yes")))
            .defer("default", "entity", JpaGuardrailTestConfig.RawUserEntity::new);
    }

    @GetMapping("/jpa-guardrail-live")
    public Object jpaGuardrailLive() {
        inertia.live("entity", JpaGuardrailTestConfig.RawUserEntity::new);
        return inertia.render("JpaGuardPage", Map.of("safe", "yes"));
    }

    @GetMapping("/jpa-guardrail-nested")
    public Object jpaGuardrailNested() {
        return inertia.render("JpaGuardPage", Map.of(
            "user", Map.of("profile", new JpaGuardrailTestConfig.RawUserEntity())));
    }

    @GetMapping("/history-default")
    public Object historyDefault() {
        return inertia.render("HistoryPage", Map.of());
    }

    @GetMapping("/history-clear-on")
    public Object historyClearOn() {
        inertia.setClearHistory(true);
        return inertia.render("HistoryPage", Map.of());
    }

    @GetMapping("/history-clear-off")
    public Object historyClearOff() {
        inertia.setClearHistory(false);
        return inertia.render("HistoryPage", Map.of());
    }

    @GetMapping("/history-encrypt-on")
    public Object historyEncryptOn() {
        inertia.setEncryptHistory(true);
        return inertia.render("HistoryPage", Map.of());
    }

    @GetMapping("/socket-id")
    public Object socketId() {
        return inertia.render("SocketPage", Map.of("socketId", InertiaRequestContext.socketId()));
    }

    @GetMapping("/live")
    public Object live() {
        inertia.live("order", TestController::resolveLiveOrder,
            new LivePropListener(LiveChannel.privateChannel("orders.1"), "OrderUpdated"));
        return inertia.render("Orders/Show", Map.of("other", "o"));
    }

    @GetMapping("/live-defer")
    public Object liveDefer() {
        return ((io.github.diovamny.spring.inertia.api.InertiaRender) inertia.render(
                "Orders/Show", Map.of("other", "o")))
            .defer("default", "stats", TestController::resolveLiveDeferred)
            .live("stats", TestController::resolveLiveDeferred,
                new LivePropListener(LiveChannel.publicChannel("stats"), "StatsUpdated"));
    }

    @GetMapping("/live-throttle")
    public Object liveThrottle() {
        inertia.live("poll", () -> "p", 2000,
            new LivePropListener(LiveChannel.publicChannel("poll"), "PollUpdated"));
        return inertia.render("Orders/Show", Map.of());
    }

    /**
     * A01: a state-changing action that publishes a real server event through
     * the configured {@code LivePropPublisher} and excludes the originating
     * connection via {@code X-Socket-Id}.
     */
    @PostMapping("/live-publish")
    public Object livePublish(
            @RequestHeader(value = "X-Socket-Id", required = false) String socketId) {
        var event = new io.github.diovamny.inertia.core.model.LivePropEvent(
            LiveChannel.privateChannel("orders.1"), "OrderUpdated",
            Map.of("revision", liveOrderResolved + 1), socketId);
        TestController.publishedEvents.add(event);
        // Publish to every connection except the one that caused the change.
        livePropPublisher.publishToOthers(event, socketId);
        return inertia.redirect("/live").with("message", "Published");
    }

    private static Map<String, Object> resolveLiveOrder() {
        liveOrderResolved++;
        return Map.of("id", 1, "status", "shipped", "revision", liveOrderResolved);
    }

    private static Map<String, Object> resolveLiveDeferred() {
        liveDeferredResolved++;
        return Map.of("total", 42);
    }
}
