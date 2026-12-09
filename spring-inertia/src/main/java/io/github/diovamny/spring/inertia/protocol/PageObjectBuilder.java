package io.github.diovamny.spring.inertia.protocol;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.web.context.annotation.RequestScope;

import io.github.diovamny.spring.inertia.api.ProvidesInertiaProperties;
import io.github.diovamny.spring.inertia.api.RenderContext;
import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.spring.inertia.internal.InertiaRequestContext;
import io.github.diovamny.spring.inertia.internal.LazyProp;
import io.github.diovamny.inertia.core.guardrail.GuardrailViolation;
import io.github.diovamny.inertia.core.guardrail.PropGuardrail;
import io.github.diovamny.inertia.core.model.DeferredProp;
import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.inertia.core.model.ScrollProp;
import io.github.diovamny.inertia.core.protocol.MergeLabels;
import io.github.diovamny.inertia.core.protocol.PartialFilter;
import io.github.diovamny.inertia.core.spi.ComponentTransformer;
import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.inertia.core.spi.UrlResolver;
import io.github.diovamny.spring.inertia.version.VersionProvider;

/**
 * Assembles the {@link PageObject} for the current visit: merges props,
 * shared/always props, flash data, validation errors, once/deferred/merge
 * metadata, applies partial reloads, resolves the URL and the asset version.
 */
@RequestScope
public class PageObjectBuilder {

    private static final org.slf4j.Logger LOG =
        org.slf4j.LoggerFactory.getLogger(PageObjectBuilder.class);

    public static final String CONTEXT_FLASH_SNAPSHOT = "inertia-flash-snapshot";
    public static final String CONTEXT_ERRORS = "inertia-validation-errors";
    public static final String CONTEXT_DEFERRED = "inertia-deferred-props";
    public static final String CONTEXT_MERGE_PROPS = "inertia-merge-props";
    public static final String CONTEXT_PREPEND_PROPS = "inertia-prepend-props";
    public static final String CONTEXT_DEEP_MERGE_PROPS = "inertia-deep-merge-props";
    public static final String CONTEXT_MATCH_PROPS_ON = "inertia-match-props-on";
    public static final String CONTEXT_SCROLL_PROPS = "inertia-scroll-props";
    public static final String CONTEXT_RESCUED_PROPS = "inertia-rescued-props";
    public static final String CONTEXT_RESCUED_CANDIDATES = "inertia-rescued-candidates";
    public static final String CONTEXT_PRESERVE_FRAGMENT = "inertia-preserve-fragment";
    public static final String CONTEXT_PRESERVE_BIG_INTEGERS = "inertia-preserve-big-integers";
    public static final String CONTEXT_LAST_PAGE = "inertia-last-page";
    public static final String CONTEXT_META = "inertia-meta";
    public static final String CONTEXT_PAGE_STATUS = "inertia-page-status";
    public static final String CONTEXT_PAGE_VERSION = "inertia-page-version";
    public static final String CONTEXT_VERSION_MISMATCH = "inertia-version-mismatch";
    public static final String CONTEXT_CUSTOM_HEADERS = "inertia-custom-headers";
    public static final String CONTEXT_ENCRYPT_HISTORY = "inertia-encrypt-history";
    public static final String CONTEXT_CLEAR_HISTORY = "inertia-clear-history";
    public static final String CONTEXT_CAMELIZE_PROPS = "inertia-camelize-props";
    /** Session attribute carrying the preserve-fragment flag across a redirect. */
    public static final String SESSION_PRESERVE_FRAGMENT = "__inertia_preserve_fragment";

    private final InertiaProperties properties;
    private final SharedDataRegistry sharedDataRegistry;
    private final OncePropRegistry oncePropRegistry;
    private final PartialReloadProcessor partialReloadProcessor;
    private final MergePropProcessor mergePropProcessor;
    private final FlashStore flashStore;
    private final VersionProvider versionProvider;
    private final ComponentTransformer componentTransformer;
    private final UrlResolver urlResolver;
    private io.github.diovamny.inertia.core.head.HeadBuilder headBuilder;
    private io.github.diovamny.spring.inertia.metrics.InertiaMetrics metrics
        = io.github.diovamny.spring.inertia.metrics.InertiaMetrics.noop();
    private PropGuardrail propGuardrail;

    /**
     * Attach the request-scoped head builder (called by auto-configuration;
     * may stay {@code null} in plain unit tests, which simply skip head
     * emission).
     */
    public void setHeadBuilder(io.github.diovamny.inertia.core.head.HeadBuilder headBuilder) {
        this.headBuilder = headBuilder;
    }

    /**
     * Attach the metrics recorder (called by auto-configuration; defaults to
     * a no-op so plain unit tests stay silent).
     */
    public void setMetrics(io.github.diovamny.spring.inertia.metrics.InertiaMetrics metrics) {
        if (metrics != null) {
            this.metrics = metrics;
        }
    }

    /** Attach the optional prop guardrail (no-op when {@code null}). */
    public void setPropGuardrail(PropGuardrail propGuardrail) {
        this.propGuardrail = propGuardrail;
    }

    private void applyPropGuardrail(String component, Map<String, Object> props) {
        if (propGuardrail == null) {
            return;
        }
        for (var violation : propGuardrail.inspect(component, props)) {
            if (violation.severity() == GuardrailViolation.ViolationSeverity.ERROR) {
                throw new InertiaJpaSerializationException(
                    "[" + violation.code() + "] " + violation.message()
                        + "\nRemediation: " + violation.remediationAdvice());
            }
            LOG.warn("[{}] {}\nRemediation: {}", violation.code(), violation.message(),
                violation.remediationAdvice());
        }
    }

    /**
     * Publish collected server head tags as the {@code head} prop when
     * {@code inertia.server-head=true}. Never overwrites an explicit
     * {@code head} prop.
     */
    private void applyServerHead(Map<String, Object> merged) {
        if (headBuilder == null || !properties.isServerHead() || headBuilder.isEmpty()) {
            return;
        }
        merged.putIfAbsent("head", headBuilder.toHtmlList());
    }

    private String alwaysErrorsKey;

    public PageObjectBuilder(InertiaProperties properties,
            SharedDataRegistry sharedDataRegistry,
            OncePropRegistry oncePropRegistry,
            PartialReloadProcessor partialReloadProcessor,
            MergePropProcessor mergePropProcessor,
            FlashStore flashStore,
            VersionProvider versionProvider,
            ComponentTransformer componentTransformer,
            UrlResolver urlResolver) {
        this.properties = properties;
        this.sharedDataRegistry = sharedDataRegistry;
        this.oncePropRegistry = oncePropRegistry;
        this.partialReloadProcessor = partialReloadProcessor;
        this.mergePropProcessor = mergePropProcessor;
        this.flashStore = flashStore;
        this.versionProvider = versionProvider;
        this.componentTransformer = componentTransformer;
        this.urlResolver = urlResolver;
    }

    /**
     * Build the page object for the given component and props.
     *
     * @param component          the frontend component
     * @param props              the page props
     * @param alwaysIncludeErrors whether validation errors are injected
     * @return the assembled page object
     */
    public PageObject build(String component, Map<String, Object> props, boolean alwaysIncludeErrors) {
        Map<String, Object> merged = new LinkedHashMap<>(props != null ? props : Map.of());
        if (isCamelizeEnabled()) {
            merged = camelize(merged);
        }

        var url = urlResolver != null
            ? urlResolver.resolve(InertiaRequestContext.uri())
            : InertiaRequestContext.uri();
        var version = resolveVersion();

        InertiaRequestContext.set(CONTEXT_PAGE_VERSION, version);
        var clientVersion = InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_VERSION);
        var isPrefetch = "true".equals(InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_PREFETCH));
        // Staleness decided in inertia-core (VersionPolicy).
        InertiaRequestContext.set(CONTEXT_VERSION_MISMATCH,
            io.github.diovamny.inertia.core.protocol.VersionPolicy.isStale(
                InertiaRequestContext.method(),
                clientVersion == null ? null : String.valueOf(clientVersion),
                version,
                isPrefetch,
                properties.isVersionRequireClientHeader()));

        var flash = resolveFlashData(merged);

        // (1) Resolve the real component name first.
        var resolvedComponent = componentTransformer != null
            ? componentTransformer.transform(component)
            : component;

        // (2) Matching partial reload against the *resolved* component.
        var partial = partialReloadProcessor.isPartialReload(resolvedComponent);

        // (3) only / except keys.
        var partialData = new LinkedHashSet<>(attrList(InertiaHeaderExtractor.CONTEXT_PARTIAL_DATA));
        var partialExcept = new LinkedHashSet<>(attrList(InertiaHeaderExtractor.CONTEXT_PARTIAL_EXCEPT));
        var renderContext = new RenderContext(component, url, partial, partialData, partialExcept);

        injectValidationErrors(merged, alwaysIncludeErrors);
        var sharedPropsList = injectSharedProps(merged, renderContext);   // (8)

        // (4) except-once applies only on full Inertia navigation; matching
        // partial reloads are governed solely by only/except filters.
        // (5) Prune keys that cannot contribute before invoking Supplier /
        //     ProvidesInertiaProperties. (6) Resolve only surviving props.
        // (7) Omit Optional.empty(); OptionalProp is never left in output.
        var propsSample = metrics.startPropsResolution();
        merged = resolvePropertyProviders(merged, renderContext, partial, partialData, partialExcept);
        applyOnceProps(merged, partial);
        applyAlwaysProps(merged);

        var deferredProps = collectDeferredProps(merged);
        var scrollProps = applyScrollProps(merged);
        var resetKeys = resetKeys();
        var mergeProps = pruneReset(stringList(CONTEXT_MERGE_PROPS), resetKeys);
        var prependProps = pruneReset(stringList(CONTEXT_PREPEND_PROPS), resetKeys);
        var deepMergeProps = pruneReset(stringList(CONTEXT_DEEP_MERGE_PROPS), resetKeys);
        var matchPropsOn = pruneReset(stringList(CONTEXT_MATCH_PROPS_ON), resetKeys);

        assertLivePropCompatibility();

        // Keys rendered into `merged` before partial filtering; `parentWasResolved`
        // for live metadata + matching partial selection.
        var renderedKeys = new LinkedHashSet<>(merged.keySet());

        if (partial) {
            if (partialReloadProcessor.isPartialReset()) {
                mergePropProcessor.reset();
            }
            merged = partialReloadProcessor.filterProps(merged, partialReloadBaseProps(merged));

            // P1-3: metadata pruning for matching partial reloads.
            mergeProps = MergeLabels.filterPartial(mergeProps, partialData, partialExcept);
            prependProps = MergeLabels.filterPartial(prependProps, partialData, partialExcept);
            deepMergeProps = MergeLabels.filterPartial(deepMergeProps, partialData, partialExcept);
            matchPropsOn = MergeLabels.filterPartial(matchPropsOn, partialData, partialExcept);

            var keptScrollKeys = new LinkedHashSet<>(
                MergeLabels.filterPartial(new ArrayList<>(scrollProps.keySet()), partialData, partialExcept));
            scrollProps.keySet().retainAll(keptScrollKeys);

            // Reset pruning ran before partial filtering.
        }

        var onceProps = new LinkedHashMap<String, io.github.diovamny.inertia.core.model.OnceProp>(
            oncePropRegistry.metadata());
        if (partial) {
            onceProps.entrySet().removeIf(entry -> {
                var prop = entry.getValue().prop();
                return prop == null
                    || MergeLabels.filterPartial(List.of(prop), partialData, partialExcept).isEmpty();
            });
        }

        merged = resolveLazyProps(merged);
        metrics.stopPropsResolution(propsSample,
            component != null ? component : "unknown");
        merged = unwrapOptionals(merged, partial);
        var rawLiveProps = LivePropRegistry.resolveInto(merged, resolvedComponent);
        var liveProps = io.github.diovamny.inertia.core.protocol.LivePropMetadataFilter.filter(
            rawLiveProps, resolvedComponent, partial, partialData, partialExcept,
            renderedKeys, sharedDataRegistry.alwaysProps().keySet());

        var rescued = rescuedKeys();

        applyServerHead(merged);
        applyPropGuardrail(resolvedComponent, merged);
        var page = new PageObject(resolvedComponent, merged, url, version,
            flash,
            deferredProps.isEmpty() || partial ? null : deferredProps,
            mergeProps.isEmpty() ? null : mergeProps,
            prependProps.isEmpty() ? null : prependProps,
            deepMergeProps.isEmpty() ? null : deepMergeProps,
            matchPropsOn.isEmpty() ? null : matchPropsOn,
            onceProps.isEmpty() ? null : onceProps,
            scrollProps.isEmpty() ? null : scrollProps,
            sharedPropsList.isEmpty() ? null : List.copyOf(sharedPropsList),
            rescued.isEmpty() ? null : List.copyOf(rescued),
            meta(),
            encryptHistoryEnabled() ? Boolean.TRUE : null,   // omit `false`
            clearHistoryEnabled() ? Boolean.TRUE : null,
            preserveFragmentEnabled() ? Boolean.TRUE : null,
            preserveBigIntegers(),
            liveProps.isEmpty() ? null : liveProps);
        return page;
    }

    private String resolveVersion() {
        var override = InertiaRequestContext.get(CONTEXT_PAGE_VERSION);
        if (override != null) {
            return String.valueOf(override);
        }
        return versionProvider != null ? versionProvider.version() : null;
    }

    private boolean isCamelizeEnabled() {
        var override = InertiaRequestContext.get(CONTEXT_CAMELIZE_PROPS);
        if (override != null) {
            return Boolean.TRUE.equals(override);
        }
        return properties.isCamelizeProps();
    }

    private boolean encryptHistoryEnabled() {
        var override = InertiaRequestContext.get(CONTEXT_ENCRYPT_HISTORY);
        if (override != null) {
            return Boolean.TRUE.equals(override);
        }
        return properties.isEncryptHistory();
    }

    private boolean clearHistoryEnabled() {
        var override = InertiaRequestContext.get(CONTEXT_CLEAR_HISTORY);
        if (override != null) {
            return Boolean.TRUE.equals(override);
        }
        return properties.isClearHistory();
    }

    private Boolean preserveBigIntegers() {
        var override = InertiaRequestContext.get(CONTEXT_PRESERVE_BIG_INTEGERS);
        return override instanceof Boolean flag ? flag : null;
    }

    private void injectValidationErrors(Map<String, Object> merged, boolean alwaysIncludeErrors) {
        var bag = InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_ERROR_BAG);
        var errors = InertiaRequestContext.get(CONTEXT_ERRORS);
        if (errors instanceof Map<?, ?> map && !map.isEmpty()) {
            var target = bag != null
                ? Map.of(String.valueOf(bag), new LinkedHashMap<>(map))
                : new LinkedHashMap<>(map);
            merged.put("errors", target);
            alwaysErrorsKey = "errors";
        } else if (alwaysIncludeErrors) {
            merged.putIfAbsent("errors", Map.of());
        }
    }

    /**
     * Drain the flash store and return the flash data delivered to the
     * client as the top-level {@code flash} page key, or {@code null}
     * when there is nothing to deliver.
     *
     * <p>The flashed values are mirrored into the page props as well
     * (legacy flat prop contract), but the {@code errors} key is kept
     * only in the props (where the validation machinery consumes it)
     * and excluded from the top-level flash so it never fires the
     * client's {@code flash} event.</p>
     *
     * @param merged the accumulated page props (mutated in place with the
     *               drained flash keys)
     * @return the top-level flash map, or {@code null} when empty
     */
    private Map<String, Object> resolveFlashData(Map<String, Object> merged) {
        if (!flashStore.hasData()
                || Boolean.TRUE.equals(InertiaRequestContext.get(CONTEXT_VERSION_MISMATCH))
                || InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_PRECOGNITION) != null) {
            return null;
        }
        var flashed = flashStore.drain();
        InertiaRequestContext.set(CONTEXT_FLASH_SNAPSHOT, flashed);
        if (flashed.isEmpty()) {
            return null;
        }
        var allowed = properties.getFlashKeys();
        var target = flashed;
        if (!allowed.isEmpty()) {
            var filtered = new LinkedHashMap<String, Object>();
            for (var key : allowed) {
                if (flashed.containsKey(key)) {
                    filtered.put(key, flashed.get(key));
                }
            }
            target = filtered;
        }
        for (var entry : target.entrySet()) {
            merged.put(entry.getKey(), entry.getValue());
        }
        var flashData = new LinkedHashMap<>(target);
        flashData.remove("errors");
        return flashData.isEmpty() ? null : flashData;
    }

    private java.util.Set<String> injectSharedProps(Map<String, Object> merged, RenderContext renderContext) {
        var contributed = new LinkedHashSet<String>();
        for (var provider : sharedDataRegistry.sharedProviders()) {
            try {
                var provided = provider.toInertiaProperties(renderContext);
                if (provided != null) {
                    for (var entry : provided.entrySet()) {
                        contributed.add(entry.getKey());
                        merged.putIfAbsent(entry.getKey(), entry.getValue());
                    }
                }
            } catch (Exception e) {
                LOG.warn("Inertia shared provider failed; skipping its props", e);
            }
        }
        for (var entry : sharedDataRegistry.sharedProps().entrySet()) {
            contributed.add(entry.getKey());
            merged.putIfAbsent(entry.getKey(), entry.getValue());
        }
        return contributed;
    }

    private static final int MAX_RESOLUTION_DEPTH = 64;

    private Map<String, Object> resolvePropertyProviders(Map<String, Object> props, RenderContext renderContext,
            boolean partial, Set<String> onlyKeys, Set<String> exceptKeys) {
        if (props == null) {
            return new LinkedHashMap<>();
        }
        var result = new LinkedHashMap<String, Object>();
        var only = onlyKeys == null ? java.util.Set.<String>of() : onlyKeys;
        var except = exceptKeys == null ? java.util.Set.<String>of() : exceptKeys;
        for (var entry : props.entrySet()) {
            var key = entry.getKey();
            var value = entry.getValue();
            var visiting = new IdentityHashMap<Object, Boolean>();
            if (value instanceof io.github.diovamny.spring.inertia.internal.OptionalProp optionalProp) {
                // Optional props: evaluate only when this matching partial
                // reload selects them; omit on full visits / unselected keys /
                // except keys; omit null / Optional.empty() results.
                if (isOptionalPropSelected(key, partial, only, except)) {
                    var resolved = evaluateOptionalProp(optionalProp, renderContext, visiting);
                    if (resolved != null) {
                        result.put(key, resolved);
                    }
                }
                continue;
            }
            if (!shouldEvaluateRootKey(key, partial, only, except)) {
                // Can't contribute to this partial reload; never invoke a
                // Supplier or ProvidesInertiaProperties. Keep raw value;
                // PartialFilter drops it.
                result.put(key, value);
                continue;
            }
            result.put(key, resolveValue(value, renderContext, visiting, 1));
        }
        return result;
    }

    /** Root-key check: can this prop contribute to the current render? */
    private boolean shouldEvaluateRootKey(String key, boolean partial,
            Set<String> onlyKeys, Set<String> exceptKeys) {
        if (!partial) {
            return true;   // full navigation evaluates everything
        }
        if (exceptKeys.contains(key)) {
            return false;   // except wins over only
        }
        if (!onlyKeys.isEmpty()
                && !io.github.diovamny.inertia.core.protocol.PartialFilter.isSelected(key, onlyKeys)) {
            return false;   // root key not selected (root matching for `key.sub`)
        }
        return true;
    }

    /** Selection check for lazy optional props on a matching partial reload. */
    private boolean isOptionalPropSelected(String key, boolean partial,
            Set<String> onlyKeys, Set<String> exceptKeys) {
        if (!partial) {
            return false;   // optional props are only evaluated on matching partial reloads
        }
        if (exceptKeys.contains(key)) {
            return false;
        }
        if (!onlyKeys.isEmpty()
                && !io.github.diovamny.inertia.core.protocol.PartialFilter.isSelected(key, onlyKeys)) {
            return false;
        }
        return true;
    }

    /** Evaluate an OptionalProp supplier once; returns {@code null} to omit. */
    private Object evaluateOptionalProp(io.github.diovamny.spring.inertia.internal.OptionalProp optionalProp,
            RenderContext renderContext, IdentityHashMap<Object, Boolean> visiting) {
        Object raw;
        try {
            raw = optionalProp.supplier().get();
        } catch (RuntimeException e) {
            LOG.warn("Inertia optional prop failed; omitting it", e);
            return null;
        }
        if (raw instanceof Optional<?> optional) {
            if (optional.isEmpty()) {
                return null;   // (7) omit Optional.empty()
            }
            raw = optional.get();
        }
        if (raw == null) {
            return null;   // (7) omit null
        }
        return resolveValue(raw, renderContext, visiting, 1);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> resolveMap(Map<String, Object> props, RenderContext renderContext,
            IdentityHashMap<Object, Boolean> visiting, int depth) {
        var result = new LinkedHashMap<String, Object>();
        if (props.isEmpty() || !begin(visiting, props)) {
            return result;
        }
        try {
            for (var entry : props.entrySet()) {
                result.put(entry.getKey(), resolveValue(entry.getValue(), renderContext, visiting, depth + 1));
            }
        } finally {
            visiting.remove(props);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private Object resolveValue(Object value, RenderContext renderContext,
            IdentityHashMap<Object, Boolean> visiting, int depth) {
        if (depth > MAX_RESOLUTION_DEPTH) {
            LOG.warn("Inertia provider resolution depth limit reached; substituting null");
            return null;
        }
        if (value == null) {
            return null;
        }
        if (value instanceof ProvidesInertiaProperties provider) {
            if (!begin(visiting, provider)) {
                return null;
            }
            try {
                Map<String, Object> provided;
                try {
                    provided = provider.toInertiaProperties(renderContext);
                } catch (Exception e) {
                    LOG.warn("Inertia provider failed; substituting null for its props", e);
                    return null;
                }
                return provided == null ? null
                    : resolveMap(new LinkedHashMap<>(provided), renderContext, visiting, depth + 1);
            } finally {
                visiting.remove(provider);
            }
        }
        if (value instanceof Map<?, ?> nestedMap) {
            return resolveMap((Map<String, Object>) nestedMap, renderContext, visiting, depth + 1);
        }
        if (value instanceof Iterable<?> iterable) {
            if (!begin(visiting, iterable)) {
                return null;
            }
            try {
                var list = new ArrayList<Object>();
                for (var item : iterable) {
                    list.add(resolveValue(item, renderContext, visiting, depth + 1));
                }
                return list;
            } finally {
                visiting.remove(iterable);
            }
        }
        Class<?> valueClass = value.getClass();
        if (valueClass.isArray()) {
            if (!begin(visiting, value)) {
                return null;
            }
            try {
                int length = Array.getLength(value);
                Object resolved = Array.newInstance(valueClass.getComponentType(), length);
                for (int i = 0; i < length; i++) {
                    Array.set(resolved, i, resolveValue(Array.get(value, i), renderContext, visiting, depth + 1));
                }
                return resolved;
            } finally {
                visiting.remove(value);
            }
        }
        if (value instanceof Supplier<?> supplier) {
            if (!begin(visiting, supplier)) {
                return null;
            }
            try {
                return resolveValue(supplier.get(), renderContext, visiting, depth + 1);
            } catch (Exception e) {
                LOG.warn("Inertia supplier failed; substituting null for its value", e);
                return null;
            } finally {
                visiting.remove(supplier);
            }
        }
        return value;
    }

    private boolean begin(IdentityHashMap<Object, Boolean> visiting, Object value) {
        if (visiting.put(value, Boolean.TRUE) != null) {
            LOG.warn("Cyclic Inertia props graph detected; substituting null");
            return false;
        }
        return true;
    }

    private void applyOnceProps(Map<String, Object> merged, boolean isPartial) {
        // `except-once` (X-Inertia-Except-Once-Props) applies only on full
        // Inertia navigation. On a matching partial reload, only/except filters
        // govern selection; an explicitly selected once-prop still resolves.
        if (isPartial) {
            return;
        }
        var exceptKeys = oncePropRegistry.exceptOnceKeys();
        if (exceptKeys.isEmpty()) {
            return;
        }
        for (var entry : oncePropRegistry.metadata().entrySet()) {
            if (exceptKeys.contains(entry.getKey())) {
                // Check against the actual prop key, not the tracking key.
                merged.remove(entry.getValue().prop());
            }
        }
    }

    private void applyAlwaysProps(Map<String, Object> merged) {
        for (var entry : alwaysPropsMap(merged).entrySet()) {
            merged.put(entry.getKey(), entry.getValue());
        }
    }

    private Map<String, Object> alwaysPropsMap(Map<String, Object> merged) {
        var map = new LinkedHashMap<String, Object>();
        for (var entry : sharedDataRegistry.alwaysProps().entrySet()) {
            map.put(entry.getKey(), entry.getValue().value());
        }
        if (alwaysErrorsKey != null && merged.containsKey(alwaysErrorsKey)) {
            map.put(alwaysErrorsKey, merged.get(alwaysErrorsKey));
        }
        return map;
    }

    /**
     * The props that survive a partial reload unconditionally: only props
     * explicitly registered as "always". Regular shared props are treated
     * as ordinary props and subject to the only/except filter.
     *
     * @param merged the accumulated page props
     * @return the base props for the partial reload filter
     */
    private Map<String, Object> partialReloadBaseProps(Map<String, Object> merged) {
        return alwaysPropsMap(merged);
    }

    @SuppressWarnings("unchecked")
    private Map<String, List<String>> collectDeferredProps(Map<String, Object> merged) {
        var registered = InertiaRequestContext.get(CONTEXT_DEFERRED);
        if (!(registered instanceof Map<?, ?> map) || map.isEmpty()) {
            return Map.of();
        }
        var groups = new LinkedHashMap<String, List<String>>();
        var isPartial = partialReloadProcessor.isPartialReload(partialComponent());
        var requested = isPartial ? requestedDeferredKeys((Map<String, DeferredProp<?>>) map) : null;
        for (var entry : ((Map<String, DeferredProp<?>>) map).entrySet()) {
            var deferred = entry.getValue();
            var members = groups.computeIfAbsent(deferred.group(), k -> new ArrayList<>());
            members.add(deferred.name());
            if (requested != null && requested.contains(deferred.name())) {
                resolveDeferred(merged, deferred);
            }
        }
        return groups;
    }

    @SuppressWarnings("unchecked")
    private java.util.Set<String> requestedDeferredKeys(Map<String, DeferredProp<?>> registered) {
        var data = partialReloadProcessor.partialData();
        if (!data.isEmpty()) {
            return new java.util.HashSet<>(data);
        }
        var except = partialReloadProcessor.partialExcept();
        if (!except.isEmpty()) {
            var keys = new java.util.HashSet<String>();
            for (var name : registered.keySet()) {
                if (!except.contains(name)) {
                    keys.add(name);
                }
            }
            return keys;
        }
        return java.util.Set.of();
    }

    private void resolveDeferred(Map<String, Object> merged, DeferredProp<?> deferred) {
        var name = deferred.name();
        if (!rescuedCandidates().contains(name)) {
            merged.put(name, deferred.resolve());
            return;
        }
        Object value;
        try {
            value = deferred.resolve();
        } catch (RuntimeException e) {
            markRescued(name);
            return;
        }
        if (value != null) {
            merged.put(name, value);
        } else {
            markRescued(name);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> resolveLazyProps(Map<String, Object> props) {
        for (var entry : props.entrySet()) {
            if (entry.getValue() instanceof LazyProp lazy) {
                var name = entry.getKey();
                if (!rescuedCandidates().contains(name)) {
                    props.put(name, lazy.resolve());
                    continue;
                }
                Object value;
                try {
                    value = lazy.resolve();
                } catch (RuntimeException e) {
                    props.remove(name);
                    markRescued(name);
                    continue;
                }
                if (value != null) {
                    props.put(name, value);
                } else {
                    props.remove(name);
                    markRescued(name);
                }
            }
        }
        return props;
    }

    private Map<String, Object> unwrapOptionals(Map<String, Object> props, boolean isPartial) {
        // (7) Omit Optional.empty(); unwrap Optional.present. Applies on both
        // full and partial visits. Partial-selection filters still decide
        // whether the key survives a matching partial reload.
        var onlyKeys = new LinkedHashSet<>(attrList(InertiaHeaderExtractor.CONTEXT_PARTIAL_DATA));
        var exceptKeys = new LinkedHashSet<>(attrList(InertiaHeaderExtractor.CONTEXT_PARTIAL_EXCEPT));
        var toRemove = new ArrayList<String>();
        var toAdd = new LinkedHashMap<String, Object>();
        for (var entry : props.entrySet()) {
            if (!(entry.getValue() instanceof Optional<?> optional)) {
                continue;
            }
            var key = entry.getKey();
            // Wrapper itself is always removed; present values are re-inserted.
            toRemove.add(key);
            boolean selected;
            if (!isPartial) {
                selected = true;   // controller-provided Optional on full visit
            } else if (!onlyKeys.isEmpty()) {
                selected = PartialFilter.isSelected(key, onlyKeys)
                    && !exceptKeys.contains(key);   // except wins
            } else if (!exceptKeys.isEmpty()) {
                selected = !exceptKeys.contains(key);
            } else {
                selected = true;
            }
            if (selected) {
                optional.ifPresent(value -> toAdd.put(key, value));
            }
        }
        toRemove.forEach(props::remove);
        props.putAll(toAdd);
        return props;
    }

    @SuppressWarnings("unchecked")
    private void assertLivePropCompatibility() {
        var liveKeys = LivePropRegistry.keys();
        if (liveKeys.isEmpty()) {
            return;
        }
        var mergeLike = new LinkedHashSet<String>();
        mergeLike.addAll(stringList(CONTEXT_MERGE_PROPS));
        mergeLike.addAll(stringList(CONTEXT_PREPEND_PROPS));
        mergeLike.addAll(stringList(CONTEXT_DEEP_MERGE_PROPS));
        mergeLike.addAll(stringList(CONTEXT_MATCH_PROPS_ON));
        var scrollKeys = new LinkedHashSet<String>();
        var registered = InertiaRequestContext.get(CONTEXT_SCROLL_PROPS);
        if (registered instanceof Map<?, ?> map) {
            for (var key : map.keySet()) {
                scrollKeys.add(String.valueOf(key));
            }
        }
        io.github.diovamny.inertia.core.protocol.LivePropCompatibility
            .assertAllCompatible(liveKeys, mergeLike, scrollKeys);
    }

    private Map<String, Map<String, Object>> applyScrollProps(Map<String, Object> merged) {
        var registered = InertiaRequestContext.get(CONTEXT_SCROLL_PROPS);
        if (!(registered instanceof Map<?, ?> map) || map.isEmpty()) {
            return Map.of();
        }
        var resetKeys = resetKeys();
        var intent = InertiaRequestContext.header("X-Inertia-Infinite-Scroll-Merge-Intent");
        var result = new LinkedHashMap<String, Map<String, Object>>();
        for (var entry : ((Map<String, ScrollProp>) map).entrySet()) {
            var key = entry.getKey();
            var spec = entry.getValue();
            var wrapper = spec.wrapperOrData();
            if (spec.value() != null) {
                merged.put(key, spec.value());
            }
            var mergePath = key + "." + wrapper;
            if ("prepend".equalsIgnoreCase(intent)) {
                addList(CONTEXT_PREPEND_PROPS, mergePath);
            } else {
                addList(CONTEXT_MERGE_PROPS, mergePath);
            }
            var metadata = spec.metadata() != null ? spec.metadata() : Map.of();
            var matchOn = metadata.get("matchOn");
            if (matchOn instanceof String s) {
                addList(CONTEXT_MATCH_PROPS_ON, mergePath + "." + s);
            } else if (matchOn instanceof List<?> list) {
                for (var path : list) {
                    addList(CONTEXT_MATCH_PROPS_ON, mergePath + "." + path);
                }
            }
            var clean = new LinkedHashMap<String, Object>();
            for (var name : List.of("merge", "previousPage", "nextPage", "currentPage", "pageName")) {
                if (metadata.containsKey(name)) {
                    clean.put(name, metadata.get(name));
                }
            }
            clean.put("reset", resetKeys.contains(key));
            result.put(key, clean);
        }
        return result;
    }

    private java.util.Set<String> resetKeys() {
        var value = InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_PARTIAL_RESET);
        return io.github.diovamny.inertia.core.protocol.MergeLabels.resetSet(
            value == null ? null : String.valueOf(value));
    }

    /**
     * Drop the reset keys from a merge metadata list. A reset of a parent
     * prop ({@code contacts}) also prunes its dotted descendants
     * ({@code contacts.data}) so the client replaces the whole subtree
     * instead of merging it with the stale cached value.
     */
    private static List<String> pruneReset(List<String> keys, java.util.Set<String> resetKeys) {
        // Reset pruning lives in inertia-core (MergeLabels).
        return io.github.diovamny.inertia.core.protocol.MergeLabels.pruneReset(keys, resetKeys);
    }

    @SuppressWarnings("unchecked")
    private List<String> rescuedCandidates() {
        var stored = InertiaRequestContext.get(CONTEXT_RESCUED_CANDIDATES);
        if (stored instanceof List<?> list) {
            return (List<String>) list;
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private List<String> rescuedKeys() {
        var stored = InertiaRequestContext.get(CONTEXT_RESCUED_PROPS);
        if (stored instanceof List<?> list) {
            return (List<String>) list;
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private void markRescued(String key) {
        var stored = InertiaRequestContext.get(CONTEXT_RESCUED_PROPS);
        List<String> list;
        if (stored instanceof List<?> existing) {
            list = (List<String>) existing;
        } else {
            list = new ArrayList<>();
        }
        if (!list.contains(key)) {
            list.add(key);
        }
        InertiaRequestContext.set(CONTEXT_RESCUED_PROPS, list);
    }

    private boolean preserveFragmentEnabled() {
        var override = InertiaRequestContext.get(CONTEXT_PRESERVE_FRAGMENT);
        if (override != null) {
            return Boolean.TRUE.equals(override);
        }
        var request = InertiaRequestContext.request();
        if (request != null) {
            var session = request.getSession(false);
            if (session != null) {
                var stored = session.getAttribute(SESSION_PRESERVE_FRAGMENT);
                if (Boolean.TRUE.equals(stored)) {
                    session.removeAttribute(SESSION_PRESERVE_FRAGMENT);
                    return true;
                }
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> meta() {
        var stored = InertiaRequestContext.get(CONTEXT_META);
        return stored instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    @SuppressWarnings("unchecked")
    private List<String> stringList(String attr) {
        var stored = InertiaRequestContext.get(attr);
        if (stored instanceof List<?> list) {
            return (List<String>) list;
        }
        return List.of();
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

    private static String partialComponent() {
        var value = InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_PARTIAL_COMPONENT);
        return value != null ? String.valueOf(value) : null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> camelize(Map<String, Object> props) {
        var result = new LinkedHashMap<String, Object>();
        for (var entry : props.entrySet()) {
            result.put(toCamelCase(entry.getKey()), camelizeValue(entry.getValue()));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Object camelizeValue(Object value) {
        if (value instanceof Map) {
            var map = (Map<String, Object>) value;
            var result = new LinkedHashMap<String, Object>();
            for (var entry : map.entrySet()) {
                result.put(toCamelCase(entry.getKey()), camelizeValue(entry.getValue()));
            }
            return result;
        }
        if (value instanceof List) {
            return ((List<?>) value).stream().map(PageObjectBuilder::camelizeValue).toList();
        }
        return value;
    }

    private static String toCamelCase(String key) {
        if (key == null || key.isEmpty()) return key;
        if (!key.contains("_")) return key;
        var parts = key.split("_");
        var sb = new StringBuilder(parts[0].toLowerCase());
        for (int i = 1; i < parts.length; i++) {
            var p = parts[i];
            if (!p.isEmpty()) {
                sb.append(Character.toUpperCase(p.charAt(0)));
                sb.append(p.substring(1).toLowerCase());
            }
        }
        return sb.toString();
    }

    private static List<String> attrList(String name) {
        var value = InertiaRequestContext.get(name);
        if (value == null) {
            return List.of();
        }
        var list = new ArrayList<String>();
        for (var part : String.valueOf(value).split(",")) {
            var trimmed = part.trim();
            if (!trimmed.isBlank()) {
                list.add(trimmed);
            }
        }
        return list;
    }
}
