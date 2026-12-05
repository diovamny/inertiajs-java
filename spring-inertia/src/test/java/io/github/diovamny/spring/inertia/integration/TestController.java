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

    private final Inertia inertia;

    public TestController(Inertia inertia) {
        this.inertia = inertia;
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

    @GetMapping("/flash")
    public Object flash() {
        return inertia.render("FlashPage", Map.of());
    }

    @GetMapping("/goto")
    public Object gotoUrl() {
        return inertia.redirect("/flash", true);
    }

    @PostMapping("/submit")
    public Object submit() {
        return inertia.redirect("/flash").with("message", "Saved");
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

    private static Map<String, Object> resolveLiveOrder() {
        liveOrderResolved++;
        return Map.of("id", 1, "status", "shipped", "revision", liveOrderResolved);
    }

    private static Map<String, Object> resolveLiveDeferred() {
        liveDeferredResolved++;
        return Map.of("total", 42);
    }
}
