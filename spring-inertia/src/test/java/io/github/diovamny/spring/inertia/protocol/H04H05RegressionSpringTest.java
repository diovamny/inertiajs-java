package io.github.diovamny.spring.inertia.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import io.github.diovamny.inertia.core.model.DeferredProp;
import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.inertia.core.spi.UrlResolver;
import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.spring.inertia.internal.InertiaRequestContext;

/** H04 (single partial decision) and H05 (camelCase header translation). */
class H04H05RegressionSpringTest {

    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/dashboard");
        request.setAttribute(InertiaHeaderExtractor.CONTEXT_URI, "/dashboard");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private PageObjectBuilder builder() {
        UrlResolver urlResolver = uri -> uri;
        return new PageObjectBuilder(new InertiaProperties(), new SharedDataRegistry(),
            new OncePropRegistry(), new PartialReloadProcessor(), new MergePropProcessor(),
            noopFlashStore(), () -> "test", null, urlResolver);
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

    @Test
    void deferredRequestedForOtherComponentIsNotResolvedButIsAnnounced() {
        var calls = new AtomicInteger();
        registerDeferred("stats", calls);
        partial("A", "stats", null);

        PageObject page = builder().build("B", new LinkedHashMap<>(), false);

        assertThat(calls).hasValue(0);
        assertThat(page.props()).doesNotContainKey("stats");
        assertThat(page.deferredProps()).containsEntry("default", java.util.List.of("stats"));
    }

    @Test
    void deferredRequestedForSameComponentResolvesOnceWithoutAnnouncement() {
        var calls = new AtomicInteger();
        registerDeferred("stats", calls);
        partial("B", "stats", null);

        PageObject page = builder().build("B", new LinkedHashMap<>(), false);

        assertThat(calls).hasValue(1);
        assertThat(page.deferredProps()).isNull();
    }

    @Test
    void camelCaseOnlyResolvesSnakeCaseSupplierExactlyOnce() {
        var calls = new AtomicInteger();
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_CAMELIZE_PROPS, true);
        var props = new LinkedHashMap<String, Object>();
        props.put("sales_total", (java.util.function.Supplier<Object>) () -> {
            calls.incrementAndGet();
            return 42;
        });
        partial("Dashboard", "salesTotal", null);

        PageObject page = builder().build("Dashboard", props, false);

        assertThat(calls).hasValue(1);
        assertThat(page.props()).containsEntry("salesTotal", 42);
        assertThat(page.props()).doesNotContainKey("sales_total");
    }

    @Test
    void camelCaseExceptSkipsSnakeCaseSupplier() {
        var calls = new AtomicInteger();
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_CAMELIZE_PROPS, true);
        var props = new LinkedHashMap<String, Object>();
        props.put("sales_total", (java.util.function.Supplier<Object>) () -> {
            calls.incrementAndGet();
            return 42;
        });
        partial("Dashboard", null, "salesTotal");

        builder().build("Dashboard", props, false);

        assertThat(calls).hasValue(0);
    }

    private void registerDeferred(String name, AtomicInteger calls) {
        Map<String, DeferredProp<?>> deferred = new LinkedHashMap<>();
        deferred.put(name, new DeferredProp<>("default", name, () -> {
            calls.incrementAndGet();
            return "value";
        }));
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_DEFERRED, deferred);
    }
}
