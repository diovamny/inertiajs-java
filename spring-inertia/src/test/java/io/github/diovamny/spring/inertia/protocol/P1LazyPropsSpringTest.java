package io.github.diovamny.spring.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.inertia.core.spi.ComponentTransformer;
import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.inertia.core.spi.UrlResolver;
import io.github.diovamny.spring.inertia.api.ProvidesInertiaProperties;
import io.github.diovamny.spring.inertia.api.RenderContext;
import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.spring.inertia.internal.InertiaImpl;
import io.github.diovamny.spring.inertia.internal.InertiaRequestContext;
import io.github.diovamny.spring.inertia.internal.OptionalProp;

/** P1-1: lazy props, Omit-Empty, except-once matrix, sharedProps, resolved-component matching. */
class P1LazyPropsSpringTest {

    private MockHttpServletRequest request;
    private SharedDataRegistry sharedData;
    private OncePropRegistry oncePropRegistry;
    private PartialReloadProcessor partialReloadProcessor;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/dashboard");
        request.setAttribute(InertiaHeaderExtractor.CONTEXT_URI, "/dashboard");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        sharedData = new SharedDataRegistry();
        oncePropRegistry = new OncePropRegistry();
        partialReloadProcessor = new PartialReloadProcessor();
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private PageObjectBuilder builder(ComponentTransformer componentTransformer) {
        UrlResolver urlResolver = uri -> uri;
        return new PageObjectBuilder(
            new InertiaProperties(), sharedData, oncePropRegistry, partialReloadProcessor,
            new MergePropProcessor(), noopFlashStore(), () -> "test", componentTransformer, urlResolver);
    }

    private PageObjectBuilder builder() {
        return builder(null);
    }

    private static FlashStore noopFlashStore() {
        return new FlashStore() {
            @Override public void put(String key, Object value) { }
            @Override public void putAll(Map<String, Object> values) { }
            @Override public Object get(String key, Object defaultValue) { return defaultValue; }
            @Override public Object pull(String key, Object defaultValue) { return defaultValue; }
            @Override public Map<String, Object> drain() { return Map.of(); }
            @Override public boolean hasData() { return false; }
        };
    }

    private void partial(String component, String only, String except) {
        InertiaRequestContext.set(InertiaHeaderExtractor.CONTEXT_PARTIAL_COMPONENT, component);
        InertiaRequestContext.set(InertiaHeaderExtractor.CONTEXT_PARTIAL_DATA, only == null ? "" : only);
        InertiaRequestContext.set(InertiaHeaderExtractor.CONTEXT_PARTIAL_EXCEPT, except == null ? "" : except);
    }

    // ---------- OptionalProp basics ----------

    @Test
    void inertiaOptionalDoesNotEvaluateAtConstruction() {
        var evaluated = new AtomicInteger();
        var inertia = new InertiaImpl(null, null, null, null, null, null, null, null, null, null, null);
        Object result = inertia.optional("expensive", () -> { evaluated.incrementAndGet(); return "x"; });
        assertThat(evaluated).hasValue(0);
        assertThat(result).isInstanceOf(OptionalProp.class);
    }

    @Test
    void optionalPropOmittedOnFullVisitWithoutEvaluation() {
        var evaluated = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("title", "t");
        merged.put("extra", new OptionalProp("extra", () -> { evaluated.incrementAndGet(); return "x"; }));

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(evaluated).hasValue(0);
        assertThat(page.props()).doesNotContainKey("extra");
    }

    @Test
    void optionalPropResolvesOnMatchingPartialWithOnly() {
        var evaluated = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("extra", new OptionalProp("extra", () -> { evaluated.incrementAndGet(); return "x"; }));
        merged.put("other", "o");
        partial("Dashboard", "extra", null);

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(evaluated).hasValue(1);
        assertThat(page.props()).containsEntry("extra", "x");
        assertThat(page.props()).doesNotContainKey("other");
    }

    @Test
    void optionalPropNotResolvedWhenOtherKeySelected() {
        var evaluated = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("extra", new OptionalProp("extra", () -> { evaluated.incrementAndGet(); return "x"; }));
        merged.put("other", "o");
        partial("Dashboard", "other", null);

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(evaluated).hasValue(0);
        assertThat(page.props()).doesNotContainKey("extra");
    }

    @Test
    void optionalPropNotResolvedWhenExcepted() {
        var evaluated = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("extra", new OptionalProp("extra", () -> { evaluated.incrementAndGet(); return "x"; }));
        partial("Dashboard", null, "extra");

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(evaluated).hasValue(0);
        assertThat(page.props()).doesNotContainKey("extra");
    }

    @Test
    void optionalPropResolvedOnMatchingPartialWithoutFilters() {
        var evaluated = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("extra", new OptionalProp("extra", () -> { evaluated.incrementAndGet(); return "x"; }));
        partial("Dashboard", null, null);

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(evaluated).hasValue(1);
        assertThat(page.props()).containsEntry("extra", "x");
    }

    @Test
    void optionalPropNotResolvedWhenComponentMismatches_butFullNavDoesNotEvaluate() {
        var evaluated = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("extra", new OptionalProp("extra", () -> { evaluated.incrementAndGet(); return "x"; }));
        partial("OtherComponent", "extra", null);   // component mismatch => full navigation

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(evaluated).hasValue(0);   // optional props are never evaluated on full navigation
        assertThat(page.props()).doesNotContainKey("extra");
    }

    @Test
    void optionalPropOmitsNullResult() {
        var merged = new LinkedHashMap<String, Object>();
        merged.put("extra", new OptionalProp("extra", () -> null));
        partial("Dashboard", "extra", null);

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(page.props()).doesNotContainKey("extra");
    }

    @Test
    void optionalPropOmitsOptionalEmptyResult() {
        var merged = new LinkedHashMap<String, Object>();
        merged.put("extra", new OptionalProp("extra", Optional::empty));
        partial("Dashboard", "extra", null);

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(page.props()).doesNotContainKey("extra");
    }

    @Test
    void optionalPropUnwrapsOptionalPresentResult() {
        var merged = new LinkedHashMap<String, Object>();
        merged.put("extra", new OptionalProp("extra", () -> Optional.of("x")));
        partial("Dashboard", "extra", null);

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(page.props()).containsEntry("extra", "x");
    }

    // ---------- Supplier / ProvidesInertiaProperties pruning ----------

    @Test
    void plainSupplierNotInvokedWhenKeyCannotContribute() {
        var evaluated = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("expensive", (java.util.function.Supplier<Object>) () -> { evaluated.incrementAndGet(); return "x"; });
        partial("Dashboard", "other", null);

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(evaluated).hasValue(0);
        assertThat(page.props()).doesNotContainKey("expensive");
    }

    @Test
    void plainSupplierInvokedOnlyForSurvivingProps() {
        var evaluatedExpensive = new AtomicInteger();
        var evaluatedOther = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("expensive", (java.util.function.Supplier<Object>) () -> { evaluatedExpensive.incrementAndGet(); return "x"; });
        merged.put("other", (java.util.function.Supplier<Object>) () -> { evaluatedOther.incrementAndGet(); return "o"; });
        partial("Dashboard", "other", null);

        builder().build("Dashboard", merged, false);

        assertThat(evaluatedExpensive).hasValue(0);
        assertThat(evaluatedOther).hasValue(1);
    }

    @Test
    void providesInertiaPropertiesNotInvokedWhenKeyCannotContribute() {
        var evaluated = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("auth", (ProvidesInertiaProperties) ctx -> { evaluated.incrementAndGet(); return Map.of("user", "u"); });
        partial("Dashboard", "other", null);

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(evaluated).hasValue(0);
        assertThat(page.props()).doesNotContainKey("auth");
    }

    @Test
    void providesInertiaPropertiesRootKeyMatchesNestedDotPath() {
        var evaluated = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("auth", (ProvidesInertiaProperties) ctx -> {
            evaluated.incrementAndGet();
            return Map.of("user", "u", "admin", "a");
        });
        partial("Dashboard", "auth.user", null);   // nested selection `auth.user`

        PageObject page = builder().build("Dashboard", merged, false);

        assertThat(evaluated).hasValue(1);   // root key `auth` selected by `auth.user`
        @SuppressWarnings("unchecked")
        var auth = (Map<String, Object>) page.props().get("auth");
        assertThat(auth).containsEntry("user", "u").doesNotContainKey("admin");
    }

    // ---------- sharedProps ----------

    @Test
    void sharedPropsIncludesSharedDataAndSharedProviders() {
        sharedData.setSharedProp("appName", "Inertia");
        sharedData.addSharedProvider(new ProvidesInertiaProperties() {
            @Override
            public Map<String, Object> toInertiaProperties(RenderContext renderContext) {
                return Map.of("user", Map.of("name", "Ada"));
            }
        });

        PageObject page = builder().build("Dashboard", Map.of(), false);

        assertThat(page.sharedProps()).contains("appName", "user");
    }

    @Test
    void pageLocalMergeDoesNotLeakIntoSharedProps_springSanity() {
        // sharedProps only lists shared keys; page-local keys don't appear.
        var merged = new LinkedHashMap<String, Object>();
        merged.put("localOnly", 1);
        PageObject page = builder().build("Dashboard", merged, false);
        assertThat(page.sharedProps()).isNullOrEmpty();
    }

    // ---------- resolved component matching ----------

    @Test
    void partialMatchingUsesResolvedComponentName() {
        var evaluated = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("extra", (java.util.function.Supplier<Object>) () -> { evaluated.incrementAndGet(); return "x"; });
        // Client sends partial-component matching the TRANSFORMED name.
        partial("users/index", "extra", null);

        ComponentTransformer transformer = name -> "users/index";
        PageObject page = builder(transformer).build("Users/Index", merged, false);   // raw name

        assertThat(evaluated).hasValue(1);   // matching used resolved component `users/index`
        assertThat(page.props()).containsEntry("extra", "x");
    }

    @Test
    void componentMismatchWhenSendingRawNameFallsBackToFullNavigation() {
        var evaluated = new AtomicInteger();
        var merged = new LinkedHashMap<String, Object>();
        merged.put("extra", (java.util.function.Supplier<Object>) () -> { evaluated.incrementAndGet(); return "x"; });
        partial("Users/Index", "extra", null);   // client sent raw name, server resolved `users/index`

        ComponentTransformer transformer = name -> "users/index";
        PageObject page = builder(transformer).build("Users/Index", merged, false);

        // matching uses resolved component; sending raw name doesn't match =>
        // full navigation (no only/except filtering).
        assertThat(evaluated).hasValue(1);
        assertThat(page.props()).containsEntry("extra", "x");
    }

    // ---------- except-once matrix ----------

    /** Register a once-prop `key`, returning merged prop map. */
    private Map<String, Object> mergedWithOnceKey(String key) {
        var merged = new LinkedHashMap<String, Object>();
        merged.put(key, "value");
        return merged;
    }

    @Test
    void exceptOnce_fullVisitWithKeyInHeader() {
        String key = "notice";
        oncePropRegistry.remember(key, null);   // tracking key == prop key
        InertiaRequestContext.set(InertiaHeaderExtractor.CONTEXT_EXCEPT_ONCE_PROPS, key);

        PageObject page = builder().build("Dashboard", mergedWithOnceKey(key), false);

        assertThat(page.props()).doesNotContainKey(key);
    }

    @Test
    void exceptOnce_fullVisitWithoutKeyInHeader() {
        String key = "notice";
        oncePropRegistry.remember(key, null);

        PageObject page = builder().build("Dashboard", mergedWithOnceKey(key), false);

        assertThat(page.props()).containsEntry(key, "value");
    }

    @Test
    void exceptOnce_matchingPartialOnlySelectingKey_resolvesEvenWhenKeyInHeader() {
        String key = "notice";
        oncePropRegistry.remember(key, null);
        InertiaRequestContext.set(InertiaHeaderExtractor.CONTEXT_EXCEPT_ONCE_PROPS, key);
        partial("Dashboard", key, null);

        PageObject page = builder().build("Dashboard", mergedWithOnceKey(key), false);

        assertThat(page.props()).containsEntry(key, "value");
    }

    @Test
    void exceptOnce_matchingPartialOnlySelectingOtherKey_doesNotResolve() {
        String key = "notice";
        oncePropRegistry.remember(key, null);
        InertiaRequestContext.set(InertiaHeaderExtractor.CONTEXT_EXCEPT_ONCE_PROPS, key);
        partial("Dashboard", "other", null);   // only=other; key can't contribute anyway

        PageObject page = builder().build("Dashboard", mergedWithOnceKey(key), false);

        assertThat(page.props()).doesNotContainKey(key);
    }

    @Test
    void exceptOnce_matchingPartialNoFilters_resolves() {
        String key = "notice";
        oncePropRegistry.remember(key, null);
        InertiaRequestContext.set(InertiaHeaderExtractor.CONTEXT_EXCEPT_ONCE_PROPS, key);
        partial("Dashboard", null, null);

        PageObject page = builder().build("Dashboard", mergedWithOnceKey(key), false);

        assertThat(page.props()).containsEntry(key, "value");
    }

    @Test
    void exceptOnce_matchingPartialExceptExcludingKey_doesNotResolve() {
        String key = "notice";
        oncePropRegistry.remember(key, null);
        InertiaRequestContext.set(InertiaHeaderExtractor.CONTEXT_EXCEPT_ONCE_PROPS, key);
        partial("Dashboard", null, key);   // except removes key

        PageObject page = builder().build("Dashboard", mergedWithOnceKey(key), false);

        assertThat(page.props()).doesNotContainKey(key);   // excluded by `except`, not `except-once`
    }

    @Test
    void exceptOnce_componentMismatch_treatedAsFullNavigation() {
        String key = "notice";
        oncePropRegistry.remember(key, null);
        InertiaRequestContext.set(InertiaHeaderExtractor.CONTEXT_EXCEPT_ONCE_PROPS, key);
        partial("OtherComponent", key, null);   // component mismatch => full nav; only can't rescue except-once

        PageObject page = builder().build("Dashboard", mergedWithOnceKey(key), false);

        assertThat(page.props()).doesNotContainKey(key);
    }
}
