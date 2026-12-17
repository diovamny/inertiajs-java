package io.github.diovamny.spring.inertia.internal;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// removed Optional import
import java.util.function.Supplier;
import org.springframework.web.context.annotation.RequestScope;

import io.github.diovamny.spring.inertia.api.Inertia;
import io.github.diovamny.spring.inertia.api.InertiaRedirect;
import io.github.diovamny.spring.inertia.api.InertiaRender;
import io.github.diovamny.spring.inertia.api.InertiaResponse;
import io.github.diovamny.spring.inertia.api.ProvidesInertiaProperties;
import io.github.diovamny.spring.inertia.api.RenderContext;
import io.github.diovamny.spring.inertia.cache.CachedPropStore;
import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.inertia.core.model.AlwaysProp;
import io.github.diovamny.inertia.core.model.DeferredProp;
import io.github.diovamny.inertia.core.protocol.LivePropCompatibility;
import io.github.diovamny.inertia.core.model.LivePropListener;
import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.inertia.core.model.RawJson;
import io.github.diovamny.inertia.core.model.ScrollProp;
import io.github.diovamny.spring.inertia.protocol.LivePropRegistry;
import io.github.diovamny.spring.inertia.protocol.PageObjectBuilder;
import io.github.diovamny.spring.inertia.protocol.PartialReloadProcessor;
import io.github.diovamny.spring.inertia.protocol.RedirectProcessor;
import io.github.diovamny.spring.inertia.protocol.ResponseProcessor;
import io.github.diovamny.spring.inertia.protocol.SharedDataRegistry;
import io.github.diovamny.spring.inertia.protocol.OncePropRegistry;
import io.github.diovamny.spring.inertia.spi.ErrorMapper;
import io.github.diovamny.inertia.core.spi.FlashStore;

/**
 * Request-scoped implementation of {@link Inertia}: records every
 * registration (shared/always/deferred/once/merge props, custom headers,
 * version overrides, error mappers) in the request context and delegates
 * the final assembly to the protocol layer.
 */
@RequestScope
public class InertiaImpl implements Inertia {

    public static final String CONTEXT_VIEW_DATA = "inertia-view-data";

    /**
     * Request-context marker meaning "version tracking is disabled for this
     * visit"; {@link io.github.diovamny.spring.inertia.protocol.PageObjectBuilder}
     * maps it to a {@code null} page version.
     */
    public static final String UNTRACKED_VERSION = "__inertia_untracked_version__";

    private final InertiaProperties properties;
    private final SharedDataRegistry sharedDataRegistry;
    private final OncePropRegistry oncePropRegistry;
    private final PartialReloadProcessor partialReloadProcessor;
    private final RedirectProcessor redirectProcessor;
    private final ResponseProcessor responseProcessor;
    private final FlashStore flashStore;
    private final CachedPropStore cachedPropStore;
    private final io.github.diovamny.inertia.core.head.HeadBuilder headBuilder;
    private final io.github.diovamny.spring.inertia.renderer.SsrCachePolicy ssrCachePolicy;
    private final String version;

    public InertiaImpl(InertiaProperties properties,
            SharedDataRegistry sharedDataRegistry,
            OncePropRegistry oncePropRegistry,
            PartialReloadProcessor partialReloadProcessor,
            RedirectProcessor redirectProcessor,
            ResponseProcessor responseProcessor,
            FlashStore flashStore,
            CachedPropStore cachedPropStore,
            io.github.diovamny.inertia.core.head.HeadBuilder headBuilder,
            io.github.diovamny.spring.inertia.renderer.SsrCachePolicy ssrCachePolicy,
            io.github.diovamny.spring.inertia.version.VersionProvider versionProvider) {
        this.properties = properties;
        this.sharedDataRegistry = sharedDataRegistry;
        this.oncePropRegistry = oncePropRegistry;
        this.partialReloadProcessor = partialReloadProcessor;
        this.redirectProcessor = redirectProcessor;
        this.responseProcessor = responseProcessor;
        this.flashStore = flashStore;
        this.cachedPropStore = cachedPropStore;
        this.headBuilder = headBuilder;
        this.ssrCachePolicy = ssrCachePolicy;
        this.version = versionProvider != null ? versionProvider.version() : null;
    }

    @Override
    public Object render() {
        return render(null, Map.of());
    }

    @Override
    public Object render(Map<String, Object> props) {
        return render(null, props);
    }

    @Override
    public Object render(String component) {
        return render(component, Map.of());
    }

    @Override
    public Object render(String component, Map<String, Object> props) {
        var result = responseProcessor.process(component, props);
        if (result instanceof InertiaResponse response) {
            return new InertiaRender(response, flashStore, ssrCachePolicy,
                lastPage(), pageStatus(), responseProcessor);
        }
        return result;
    }

    private PageObject lastPage() {
        var stored = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_LAST_PAGE);
        return stored instanceof PageObject page ? page : null;
    }

    private int pageStatus() {
        var stored = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_PAGE_STATUS);
        return stored instanceof Integer status ? status : 200;
    }

    @Override
    public Object render(ProvidesInertiaProperties provider) {
        return render((String) null, provider);
    }

    @Override
    public Object render(String component, ProvidesInertiaProperties provider) {
        return render(component, provider != null ? provider.toInertiaProperties(createRenderContext(component)) : Map.of());
    }

    @Override
    public Object render(String component, ProvidesInertiaProperties provider, Map<String, Object> meta) {
        if (meta != null) {
            InertiaRequestContext.set(PageObjectBuilder.CONTEXT_META, meta);
        }
        return render(component, provider);
    }

    private RenderContext createRenderContext(String component) {
        String url = InertiaRequestContext.uri();
        boolean partial = partialReloadProcessor.isPartialReload(component);
        var partialData = new java.util.LinkedHashSet<>(partialReloadProcessor.partialData());
        var partialExcept = new java.util.LinkedHashSet<>(partialReloadProcessor.partialExcept());
        return new RenderContext(component, url, partial, partialData, partialExcept);
    }

    @Override
    public Object render(String component, Map<String, Object> props, Map<String, Object> meta) {
        if (meta != null) {
            InertiaRequestContext.set(PageObjectBuilder.CONTEXT_META, meta);
        }
        return render(component, props);
    }

    @Override
    public void viewData(String key, Object value) {
        var viewData = viewDataRegistry();
        viewData.put(key, value);
        InertiaRequestContext.set(CONTEXT_VIEW_DATA, viewData);
    }

    @Override
    public void viewData(Map<String, Object> data) {
        if (data != null) {
            var viewData = viewDataRegistry();
            viewData.putAll(data);
            InertiaRequestContext.set(CONTEXT_VIEW_DATA, viewData);
        }
    }

    @Override
    public InertiaResponse with(PageObject page, int status) {
        return responseProcessor.serialize(page, status);
    }

    @Override
    public InertiaRedirect redirect(String url) {
        return redirectProcessor.redirect(url, false);
    }

    @Override
    public InertiaRedirect redirect(String url, boolean fullPage) {
        return redirectProcessor.redirect(url, fullPage);
    }

    @Override
    public InertiaRedirect back() {
        return redirectProcessor.back();
    }

    @Override
    public InertiaRedirect back(String fallback) {
        return redirectProcessor.back(fallback);
    }

    @Override
    public InertiaRedirect back(int status, Map<String, String> headers) {
        return redirectProcessor.back(status, headers);
    }

    @Override
    public InertiaRedirect back(int status, Map<String, String> headers, String fallback) {
        return redirectProcessor.back(status, headers, fallback);
    }

    @Override
    public InertiaRedirect location(String url) {
        return redirectProcessor.location(url);
    }

    @Override
    public Object render(io.github.diovamny.inertia.core.result.InertiaPageResult result) {
        if (result.preserveBigIntegers()) {
            InertiaRequestContext.set(PageObjectBuilder.CONTEXT_PRESERVE_BIG_INTEGERS, Boolean.TRUE);
        }
        if (!result.meta().isEmpty()) {
            var mergedMeta = new java.util.LinkedHashMap<String, Object>();
            var existing = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_META);
            if (existing instanceof java.util.Map<?, ?> map) {
                for (var entry : map.entrySet()) {
                    if (entry.getKey() instanceof String key) mergedMeta.put(key, entry.getValue());
                }
            }
            mergedMeta.putAll(result.meta());   // propagate; keep previous metadata
            InertiaRequestContext.set(PageObjectBuilder.CONTEXT_META, mergedMeta);
        }
        return render(result.component(), result.props());
    }

    @Override
    public InertiaRedirect redirect(
            io.github.diovamny.inertia.core.result.InertiaRedirectResult result) {
        return redirect(result.url(), result.fullPage());
    }

    @Override
    public InertiaRedirect location(
            io.github.diovamny.inertia.core.result.InertiaLocationResult result) {
        return location(result.url());
    }

    @Override
    public void flash(String key, Object value) {
        flashStore.put(key, value);
    }

    @Override
    public void forgetFlashed(String... keys) {
        if (keys == null || keys.length == 0) {
            return;
        }
        flashStore.forget(keys);
    }

    @Override
    public Object share(String key, Object value) {
        sharedDataRegistry.setSharedProp(key, value);
        return value;
    }

    @Override
    public Object share(Map<String, Object> values) {
        sharedDataRegistry.setSharedProps(values);
        return values;
    }

    @Override
    public Object share(ProvidesInertiaProperties provider) {
        sharedDataRegistry.addSharedProvider(provider);
        return provider;
    }

    @Override
    public Object shared(String key) {
        return sharedDataRegistry.sharedProp(key);
    }

    @Override
    public Object shared(String key, Object defaultValue) {
        return sharedDataRegistry.sharedProp(key, defaultValue);
    }

    @Override
    public void flushShared() {
        sharedDataRegistry.flushShared();
    }

    @Override
    public io.github.diovamny.inertia.core.head.HeadBuilder head() {
        return headBuilder;
    }

    @Override
    public Object always(String key, Object value) {
        sharedDataRegistry.setAlwaysProp(key, AlwaysProp.of(value));
        return value;
    }

    @Override
    public Object always(Map<String, Object> values) {
        for (var entry : values.entrySet()) {
            sharedDataRegistry.setAlwaysProp(entry.getKey(), AlwaysProp.of(entry.getValue()));
        }
        return values;
    }

    @Override
    public String deferred(String group, String name, Supplier<Object> resolver) {
        var deferred = deferredRegistry();
        deferred.put(name, new DeferredProp<>(group, name, resolver));
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_DEFERRED, deferred);
        return name;
    }

    @Override
    public Object deferred(Map<String, DeferredProp<Object>> props) {
        var deferred = deferredRegistry();
        deferred.putAll(props);
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_DEFERRED, deferred);
        return props;
    }

    @Override
    public void live(String key, Supplier<Object> resolver, LivePropListener... listeners) {
        LivePropRegistry.register(key, resolver, null, listeners);
        // Fail fast instead of silently dropping a capability at build time.
        LivePropCompatibility.assertCompatible(key, mergeLikePaths(), scrollRegistry().keySet());
    }

    @Override
    public void live(String key, Supplier<Object> resolver, int throttleMs,
            LivePropListener... listeners) {
        if (throttleMs < 0) {
            throw new IllegalArgumentException("live prop throttle must not be negative");
        }
        LivePropRegistry.register(key, resolver, throttleMs, listeners);
    }

    @Override
    public Object once(String key, Object value) {
        oncePropRegistry.remember(key, null);
        return value;
    }

    @Override
    public Object once(String key, Object value, Duration ttl) {
        oncePropRegistry.remember(key, ttl);
        return value;
    }

    @Override
    public Object once(String key, Object value, String customKey) {
        oncePropRegistry.remember(key, customKey, null);
        return value;
    }

    @Override
    public Object once(String key, Object value, String customKey, Duration ttl) {
        oncePropRegistry.remember(key, customKey, ttl);
        return value;
    }

    @Override
    public Object merge(String key, Object value) {
        return merge(key, value, MergeRule.MERGE);
    }

    @Override
    public Object merge(String key, Object value, MergeRule rule) {
        assertNotLive(key);
        switch (rule) {
            case MERGE -> addList(PageObjectBuilder.CONTEXT_MERGE_PROPS, key);
            case PREPEND -> addList(PageObjectBuilder.CONTEXT_PREPEND_PROPS, key);
            case DEEP_MERGE -> addList(PageObjectBuilder.CONTEXT_DEEP_MERGE_PROPS, key);
            default -> throw new IllegalArgumentException("Unknown merge rule: " + rule);
        }
        return value;
    }

    @Override
    public Object merge(String key, Object value, MergeRule rule, String... matchOn) {
        merge(key, value, rule);
        for (var field : matchOn) {
            if (field != null && !field.isBlank()) {
                addList(PageObjectBuilder.CONTEXT_MATCH_PROPS_ON, key + "." + field);
            }
        }
        return value;
    }

    @Override
    public Object merge(Map<String, Object> values, MergeRule rule) {
        for (var key : values.keySet()) {
            merge(key, values.get(key), rule);
        }
        return values;
    }

    @Override
    public io.github.diovamny.inertia.core.model.MergeableBuilder mergeable(String key, Object value) {
        return io.github.diovamny.inertia.core.model.MergeableBuilder.of(key, value, this::applyMergePlan);
    }

    @Override
    public Object applyMergePlan(io.github.diovamny.inertia.core.model.MergePlan plan) {
        if (plan == null) {
            throw new IllegalArgumentException("MergePlan must not be null");
        }
        var planPaths = new ArrayList<String>();
        planPaths.addAll(plan.qualifiedMergePaths());
        planPaths.addAll(plan.qualifiedPrependPaths());
        planPaths.addAll(plan.qualifiedDeepMergePaths());
        planPaths.addAll(plan.qualifiedMatchPaths());
        LivePropCompatibility.assertAllCompatible(LivePropRegistry.keys(), planPaths, List.of());
        for (var path : plan.qualifiedMergePaths()) {
            addList(PageObjectBuilder.CONTEXT_MERGE_PROPS, path);
        }
        for (var path : plan.qualifiedPrependPaths()) {
            addList(PageObjectBuilder.CONTEXT_PREPEND_PROPS, path);
        }
        for (var path : plan.qualifiedDeepMergePaths()) {
            addList(PageObjectBuilder.CONTEXT_DEEP_MERGE_PROPS, path);
        }
        for (var path : plan.qualifiedMatchPaths()) {
            addList(PageObjectBuilder.CONTEXT_MATCH_PROPS_ON, path);
        }
        return plan.value();
    }

    @Override
    public Object rawJson(String json) {
        return RawJson.of(json);
    }

    @Override
    public Object optional(String key, Supplier<Object> callback) {
        // Lazy: nothing is evaluated at construction. PageObjectBuilder decides
        // from partial-reload headers whether this prop is included.
        return new io.github.diovamny.spring.inertia.internal.OptionalProp(key, callback);
    }

    @Override
    public Object cached(String key, Supplier<Object> resolver) {
        return cached(key, null, resolver);
    }

    @Override
    public Object cached(String key, Duration ttl, Supplier<Object> resolver) {
        return new LazyProp(() -> cachedPropStore.compute(key, ttl, resolver));
    }

    @Override
    public void setVersion(String version) {
        // A null/blank version disables tracking for the visit (H06.5), which
        // is distinct from "no override" (resolve from the provider).
        if (version == null || version.isBlank()) {
            clearVersion();
            return;
        }
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_PAGE_VERSION, version);
    }

    @Override
    public void clearVersion() {
        // Explicit "untracked" marker; PageObjectBuilder maps it to no
        // version so the client is never answered with a 409.
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_PAGE_VERSION, UNTRACKED_VERSION);
    }

    @Override
    public void setEncryptHistory(boolean encrypt) {
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_ENCRYPT_HISTORY, encrypt);
    }

    @Override
    public void setClearHistory(boolean clear) {
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_CLEAR_HISTORY, clear);
    }

    @Override
    public void setCamelizeProps(boolean camelize) {
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_CAMELIZE_PROPS, camelize);
    }

    @Override
    public void handleErrorUsing(ErrorMapper mapper) {
        InertiaRequestContext.set(ErrorResponseFactory.CONTEXT_KEY, mapper);
    }

    @Override
    public Object rememberScrollProp(String key, Object value) {
        var scroll = scrollRegistry();
        scroll.put(key, new ScrollProp(value, null, Map.of("merge", Boolean.TRUE)));
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_SCROLL_PROPS, scroll);
        return value;
    }

    @Override
    public void scroll(String key, Map<String, Object> metadata) {
        scroll(key, null, metadata);
    }

    @Override
    public void scroll(String key, Object value, Map<String, Object> metadata) {
        LivePropCompatibility.assertAllCompatible(LivePropRegistry.keys(), List.of(), List.of(key));
        var scroll = scrollRegistry();
        scroll.put(key, new ScrollProp(value, null, metadata != null ? metadata : Map.of()));
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_SCROLL_PROPS, scroll);
    }

    @Override
    public void rescue(String key) {
        var rescued = rescuedRegistry();
        if (!rescued.contains(key)) {
            rescued.add(key);
        }
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_RESCUED_CANDIDATES, rescued);
    }

    @Override
    public void preserveFragment(boolean preserve) {
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_PRESERVE_FRAGMENT, preserve);
        var request = InertiaRequestContext.request();
        if (request != null) {
            var session = request.getSession(true);
            if (preserve) {
                session.setAttribute(PageObjectBuilder.SESSION_PRESERVE_FRAGMENT, Boolean.TRUE);
            } else {
                session.removeAttribute(PageObjectBuilder.SESSION_PRESERVE_FRAGMENT);
            }
        }
    }

    @Override
    public void preserveBigIntegers(boolean preserve) {
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_PRESERVE_BIG_INTEGERS, preserve);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> viewDataRegistry() {
        var stored = InertiaRequestContext.get(CONTEXT_VIEW_DATA);
        if (stored instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    private Map<String, DeferredProp<Object>> deferredRegistry() {
        var stored = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_DEFERRED);
        if (stored instanceof Map<?, ?> map) {
            return (Map<String, DeferredProp<Object>>) map;
        }
        return new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    private Map<String, ScrollProp> scrollRegistry() {
        var stored = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_SCROLL_PROPS);
        if (stored instanceof Map<?, ?> map) {
            return (Map<String, ScrollProp>) map;
        }
        return new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    private List<String> rescuedRegistry() {
        var stored = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_RESCUED_CANDIDATES);
        if (stored instanceof List<?> list) {
            return (List<String>) list;
        }
        return new ArrayList<>();
    }

    @SuppressWarnings("unchecked")
    private void addList(String attr, String key) {
        var stored = InertiaRequestContext.get(attr);
        List<String> list;
        if (stored instanceof List<?> existing) {
            list = (List<String>) existing;
        } else {
            list = new ArrayList<>();
        }
        list.add(key);
        InertiaRequestContext.set(attr, list);
    }

    @SuppressWarnings("unchecked")
    private static List<String> contextList(String attr) {
        return InertiaRequestContext.get(attr) instanceof List<?> list
            ? (List<String>) list
            : List.of();
    }

    /** Every merge/prepend/deep-merge/matchOn path registered so far. */
    private static List<String> mergeLikePaths() {
        var paths = new ArrayList<String>();
        paths.addAll(contextList(PageObjectBuilder.CONTEXT_MERGE_PROPS));
        paths.addAll(contextList(PageObjectBuilder.CONTEXT_PREPEND_PROPS));
        paths.addAll(contextList(PageObjectBuilder.CONTEXT_DEEP_MERGE_PROPS));
        paths.addAll(contextList(PageObjectBuilder.CONTEXT_MATCH_PROPS_ON));
        return paths;
    }

    /** Reject a merge-like path that overlaps an already registered live prop. */
    private static void assertNotLive(String path) {
        LivePropCompatibility.assertAllCompatible(
            LivePropRegistry.keys(), List.of(path), List.of());
    }
}
