package io.github.diovamny.quarkus.inertia.protocol;

import java.lang.reflect.Array;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import io.smallrye.mutiny.Uni;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServerRequest;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;

import io.github.diovamny.inertia.core.guardrail.GuardrailViolation;
import io.github.diovamny.inertia.core.guardrail.PropGuardrail;
import io.github.diovamny.inertia.core.head.HeadBuilder;
import io.github.diovamny.quarkus.inertia.api.ProvidesInertiaProperties;
import io.github.diovamny.quarkus.inertia.api.RenderContext;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.inertia.core.model.AlwaysProp;
import io.github.diovamny.inertia.core.model.LivePropMetadata;
import io.github.diovamny.inertia.core.model.OnceProp;
import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.inertia.core.protocol.MergeLabels;
import io.github.diovamny.inertia.core.spi.ComponentTransformer;
import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.inertia.core.spi.UrlResolver;
import io.github.diovamny.quarkus.inertia.version.VersionProvider;

/**
 * Application-scoped assembler of the {@link PageObject}: collects shared,
 * optional, once, merge, scroll and flash props, drains the flash store,
 * applies partial reloads and component/URL transformers, and produces the
 * final page object consumed by the response processors.
 * Per-request state is stored in the Vert.x {@link RoutingContext}.
 */
@ApplicationScoped
public class PageObjectBuilder {

    private static final org.jboss.logging.Logger LOG =
        org.jboss.logging.Logger.getLogger(PageObjectBuilder.class);

    /** Session attribute carrying the preserve-fragment flag across a redirect. */
    public static final String SESSION_PRESERVE_FRAGMENT = "__inertia_preserve_fragment";

    private final SharedDataRegistry sharedData;
    private final VersionProvider versionProvider;
    private final PartialReloadProcessor partialReloadProcessor;
    private final OncePropRegistry oncePropRegistry;
    private final MergePropProcessor mergePropProcessor;
    private final FlashStore flashStore;
    private final CurrentVertxRequest currentVertxRequest;
    private final InertiaConfig config;
    private final Instance<ComponentTransformer> componentTransformer;
    private final Instance<UrlResolver> urlResolver;
    private PropGuardrail propGuardrail;

    @Inject
    HeadBuilder headBuilder;

    @Inject
    io.github.diovamny.quarkus.inertia.metrics.InertiaMetrics metrics
        = io.github.diovamny.quarkus.inertia.metrics.InertiaMetrics.noop();

    @Inject
    public PageObjectBuilder(
            SharedDataRegistry sharedData,
            VersionProvider versionProvider,
            PartialReloadProcessor partialReloadProcessor,
            OncePropRegistry oncePropRegistry,
            MergePropProcessor mergePropProcessor,
            FlashStore flashStore,
            CurrentVertxRequest currentVertxRequest,
            InertiaConfig config,
            Instance<ComponentTransformer> componentTransformer,
            Instance<UrlResolver> urlResolver,
            Instance<PropGuardrail> propGuardrail) {
        this.sharedData = sharedData;
        this.versionProvider = versionProvider;
        this.partialReloadProcessor = partialReloadProcessor;
        this.oncePropRegistry = oncePropRegistry;
        this.mergePropProcessor = mergePropProcessor;
        this.flashStore = flashStore;
        this.currentVertxRequest = currentVertxRequest;
        this.config = config;
        this.componentTransformer = componentTransformer;
        this.urlResolver = urlResolver;
        if (propGuardrail != null && propGuardrail.isResolvable()) {
            this.propGuardrail = propGuardrail.get();
        }
    }

    PageObjectBuilder(
            SharedDataRegistry sharedData,
            VersionProvider versionProvider,
            PartialReloadProcessor partialReloadProcessor,
            OncePropRegistry oncePropRegistry,
            MergePropProcessor mergePropProcessor,
            FlashStore flashStore,
            CurrentVertxRequest currentVertxRequest,
            InertiaConfig config,
            Instance<ComponentTransformer> componentTransformer,
            Instance<UrlResolver> urlResolver) {
        this(sharedData, versionProvider, partialReloadProcessor, oncePropRegistry, mergePropProcessor,
            flashStore, currentVertxRequest, config, componentTransformer, urlResolver, null);
    }

    PageObjectBuilder(
            SharedDataRegistry sharedData,
            VersionProvider versionProvider,
            PartialReloadProcessor partialReloadProcessor,
            OncePropRegistry oncePropRegistry,
            MergePropProcessor mergePropProcessor,
            FlashStore flashStore,
            CurrentVertxRequest currentVertxRequest,
            InertiaConfig config) {
        this(sharedData, versionProvider, partialReloadProcessor, oncePropRegistry, mergePropProcessor,
            flashStore, currentVertxRequest, config, null, null, null);
    }

    /** Attach an optional prop guardrail (no-op when {@code null}). */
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
            LOG.warnf("[%s] %s%nRemediation: %s", violation.code(), violation.message(),
                violation.remediationAdvice());
        }
    }

    // ========================================================================
    // Reactive API (existing)
    // ========================================================================

    public Uni<PageObject> build(String component, Map<String, Object> props) {
        return build(component, props, isCurrentRequestPartial(resolveComponent(component)));
    }

    public Uni<PageObject> build(String component, Map<String, Object> props, boolean isPartial) {
        // Flash is drained eagerly: a chained render(...).flash(...) targets
        // the NEXT page, never the page being rendered. Everything else is
        // assembled lazily so registrations made by the fluent
        // InertiaRender#defer(...)/#live(...) chain after render() are visible.
        var flashSnapshot = drainFlashEagerly();
        return Uni.createFrom().deferred(() -> {
            var state = assemble(component, props, isPartial, flashSnapshot);
            var propsSample = metrics.startPropsResolution();
            return resolveSupplierProps(state.allProps, state.partialContext, state.renderContext)
                .chain(resolvedProps -> LivePropRegistry.resolveInto(
                    resolvedProps, state.resolvedComponent, state.partialContext, state.deferredKeys))
                .onTermination().invoke(() -> metrics.stopPropsResolution(propsSample, state.resolvedComponent))
                .map(resolvedProps -> {
                    state.livePropsOut = collectLiveProps(
                        LivePropRegistry.metadata(), state.resolvedComponent,
                        state.renderContext, renderedKeysSnapshot(state), resolvedProps);
                    return finish(state, resolvedProps);
                });
        });
    }

    /**
     * Shared assembly for {@link #build(String, Map, boolean)} and
     * {@link #buildSync(String, Map, boolean)}: resolves the component, gathers
     * props (explicit/instance/shared/once/optional) and computes every page-level
     * flag. Supplier-backed values stay unresolved here; resolution is the only
     * sync/async divergence (see {@link #finish(Assembly, Map)}).
     */
    private Assembly assemble(String component, Map<String, Object> props, boolean isPartial) {
        return assemble(component, props, isPartial, null);
    }

    private Assembly assemble(String component, Map<String, Object> props, boolean isPartial,
            Map<String, Object> preDrainedFlash) {
        var state = new Assembly();
        state.resolvedComponent = resolveComponent(component);
        // H05/H09: translate client paths from declarations before any
        // supplier/provider is evaluated.
        var declarations = collectPropDeclarations(props);
        var mapper = io.github.diovamny.inertia.core.protocol.PropPathMapper.fromDeclarations(
            declarations, config.camelizeProps());
        var currentCtx = Vertx.currentContext();
        if (currentCtx != null) {
            InertiaContextLocals.put(currentCtx, "inertia-prop-path-mapper", mapper);
        } else {
            unitTestMapper = mapper;   // unit tests without a Vert.x context
        }
        state.partialContext = buildPartialReloadContext();
        var renderContext = createRenderContext(state.resolvedComponent, isPartial, state.partialContext);

        var allProps = new HashMap<String, Object>();
        if (props != null && !props.isEmpty()) {
            allProps.putAll(props);
        } else {
            allProps.putAll(instanceProps());
        }
        // H02.1/H02.2: an explicit page declaration wins by key presence,
        // even when its value is null. Shared values must never overwrite it.
        for (var entry : sharedData.getAll().entrySet()) {
            allProps.putIfAbsent(entry.getKey(), entry.getValue());
        }
        injectSharedProviders(allProps, renderContext);
        allProps = new HashMap<>(resolvePropertyProviders(allProps, renderContext));
        state.allProps = allProps;
        state.renderContext = renderContext;

        state.flashOut = resolveFlashData(allProps, preDrainedFlash);

        state.onceMetadata = oncePropRegistry.metadata();
        var exceptOnceKeys = new java.util.HashSet<>(exceptOncePropKeys());
        if (isPartial) {
            // H10: on a matching partial reload, only/except govern selection.
            // A once prop selected by the partial must resolve even when the
            // client already saw its tracking key. `except` wins. When neither
            // filter is present, every eligible prop is selected.
            var onlyData = state.partialContext == null ? java.util.Set.<String>of()
                : translatePaths(state.partialContext.hasData() ? state.partialContext.data() : java.util.Set.of());
            var exceptData = state.partialContext == null ? java.util.Set.<String>of()
                : translatePaths(state.partialContext.hasExcept() ? state.partialContext.except() : java.util.Set.of());
            for (var entry : state.onceMetadata.entrySet()) {
                var prop = entry.getValue().prop();
                boolean selected = (state.partialContext == null || !state.partialContext.hasData()
                    || io.github.diovamny.inertia.core.protocol.PartialFilter.isSelected(prop, onlyData))
                    && !io.github.diovamny.inertia.core.protocol.PartialFilter.isSelected(prop, exceptData);
                if (selected) {
                    exceptOnceKeys.remove(entry.getKey());
                }
            }
        }
        if (oncePropRegistry.hasProps()) {
            var onceValues = oncePropRegistry.drain(exceptOnceKeys);
            allProps.putAll(mergePropProcessor.merge(allProps, onceValues));
            // Eager once values passed explicitly to render() must honor
            // Except-Once-Props too (parity with Spring's applyOnceProps
            // removal): the drain above only withholds registry values.
            var suppressed = new java.util.HashSet<>(exceptOnceKeys);
            for (var entry : state.onceMetadata.entrySet()) {
                if (suppressed.contains(entry.getKey()) && entry.getValue() != null
                        && entry.getValue().prop() != null) {
                    allProps.remove(entry.getValue().prop());
                }
            }
        }

        wrapScrollPropValues(allProps);

        var errors = resolveErrors();
        if (!allProps.containsKey("errors")) {
            boolean hasErrors = errors instanceof Map<?, ?> errs && !errs.isEmpty();
            if (config.alwaysIncludeErrors() || hasErrors) {
                allProps.put("errors", AlwaysProp.of(errors));
            }
        }

        state.url = resolveUrl(currentUrl());
        state.version = versionProvider.getVersion();
        var chainedDeferred = DeferredPropRegistry.entries();
        var deferredGroups = mergeDeferredGroups(sharedData.getDeferredPropGroups(), chainedDeferred);
        var deferredKeys = deferredGroups.values().stream()
            .flatMap(List::stream)
            .collect(java.util.stream.Collectors.toSet());
        state.deferredKeys = deferredKeys;

        if (!isPartial) {
            deferredKeys.forEach(allProps::remove);
        }

        // defer(...) chained after render(): the resolver is not part of
        // sharedData, so it is injected as a supplier only when the partial
        // reload selects it. A full visit removes the key entirely.
        if (!chainedDeferred.isEmpty()) {
            var partialForComponent = isPartial && state.partialContext != null
                && state.partialContext.matchesComponent(state.resolvedComponent);
            for (var spec : chainedDeferred.values()) {
                boolean selected = partialForComponent
                    && isChainedDeferredSelected(spec.key(), state.partialContext);
                if (selected) {
                    allProps.put(spec.key(), spec.resolver());
                } else {
                    allProps.remove(spec.key());
                }
            }
        }

        if (isPartial) {
            for (var entry : sharedData.getOptionalProps().entrySet()) {
                boolean selected;
                if (state.partialContext.hasData()) {
                    // H09.3: a nested path selects the optional root.
                    selected = io.github.diovamny.inertia.core.protocol.PartialFilter.isSelected(
                        entry.getKey(), state.partialContext.data());
                } else if (state.partialContext.hasExcept()) {
                    selected = !state.partialContext.except().contains(entry.getKey());
                } else {
                    selected = true;
                }
                if (selected) {
                    allProps.put(entry.getKey(), entry.getValue());
                }
            }
        }

        state.deferredProps = isPartial || deferredGroups.isEmpty() ? null : deferredGroups;
        var resetKeys = resetProps();
        var mergeProps = MergeLabels.pruneReset(new java.util.ArrayList<>(sharedData.getMergePropKeys()), resetKeys);
        var prependProps = MergeLabels.pruneReset(new java.util.ArrayList<>(sharedData.getPrependPropKeys()), resetKeys);
        var deepMergeProps = MergeLabels.pruneReset(new java.util.ArrayList<>(sharedData.getDeepMergePropKeys()), resetKeys);
        var matchPropsOn = MergeLabels.pruneReset(new java.util.ArrayList<>(sharedData.getMatchPropKeys()), resetKeys);
        state.onceProps = state.onceMetadata.isEmpty() ? null : state.onceMetadata;
        state.scrollProps = sharedData.hasScrollProps()
            ? buildScrollProps(mergeProps, prependProps, matchPropsOn)
            : null;
        state.mergePropsOut = mergeProps.isEmpty() ? null : mergeProps;
        state.prependPropsOut = prependProps.isEmpty() ? null : prependProps;
        state.deepMergePropsOut = deepMergeProps.isEmpty() ? null : java.util.Collections.unmodifiableList(deepMergeProps);
        state.matchPropsOnOut = matchPropsOn.isEmpty() ? null : matchPropsOn;
        state.sharedKeys = sharedData.getSharedKeys();
        state.meta = sharedData.hasMeta() ? sharedData.getMeta() : null;

        assertLivePropCompatibility();

        state.encryptHistoryVal = encryptHistory();
        state.clearHistoryVal = clearHistory();
        state.preserveFragmentVal = preserveFragment();
        state.preserveBigIntegersVal = preserveBigIntegers();
        return state;
    }

    /**
     * Shared finish for {@link #build(String, Map, boolean)} and
     * {@link #buildSync(String, Map, boolean)}: wraps the resolved props with
     * head/flash/metadata and applies partial, always-prop and camelize stages.
     */
    private PageObject finish(Assembly state, Map<String, Object> resolvedProps) {
        // Parity with Spring: inspect the fully resolved props, after suppliers
        // and live props have run, and immediately before the PageObject exists.
        applyPropGuardrail(state.resolvedComponent, resolvedProps);
        var rescuedProps = sharedData.hasRescuedProps()
            ? sharedData.getActuallyRescuedProps()
            : null;

        var page = new PageObject(state.resolvedComponent, copyOfNullTolerant(withServerHead(resolvedProps)), state.url, state.version,
            state.flashOut, state.deferredProps, state.mergePropsOut, state.prependPropsOut, state.deepMergePropsOut, state.matchPropsOnOut,
            state.onceProps, state.scrollProps, state.sharedKeys.isEmpty() ? null : state.sharedKeys, rescuedProps, state.meta,
            Boolean.TRUE.equals(state.encryptHistoryVal) ? Boolean.TRUE : null,   // omit `false`
            Boolean.TRUE.equals(state.clearHistoryVal) ? Boolean.TRUE : null,
            Boolean.TRUE.equals(state.preserveFragmentVal) ? Boolean.TRUE : null,
            state.preserveBigIntegersVal,
            state.livePropsOut == null || state.livePropsOut.isEmpty() ? null : state.livePropsOut);

        page = expandDotNotation(page);

        if (state.partialContext != null) {
            page = partialReloadProcessor.apply(page, state.partialContext);
        }

        page = unwrapAlwaysProps(page);

        if (config.camelizeProps()) {
            page = io.github.diovamny.inertia.core.protocol.CamelizeProps.apply(page);   // once, on final page
        }

        return page;
    }

    /** Mutable assembly state shared by {@link #build} and {@link #buildSync}. */
    static final class Assembly {
        String resolvedComponent;
        PartialReloadProcessor.PartialReloadContext partialContext;
        Map<String, Object> allProps;
        RenderContext renderContext;
        Map<String, Object> flashOut;
        Map<String, OnceProp> onceMetadata;
        String url;
        String version;
        Map<String, List<String>> deferredProps;
        List<String> mergePropsOut;
        List<String> prependPropsOut;
        List<String> deepMergePropsOut;
        List<String> matchPropsOnOut;
        Map<String, OnceProp> onceProps;
        Map<String, Map<String, Object>> scrollProps;
        List<String> sharedKeys;
        Map<String, Object> meta;
        Boolean encryptHistoryVal;
        Boolean clearHistoryVal;
        Boolean preserveFragmentVal;
        Boolean preserveBigIntegersVal;
        Set<String> deferredKeys;
        Map<String, LivePropMetadata> livePropsOut;
    }

    // ========================================================================
    // Synchronous API (new)
    // ========================================================================

    /**
     * Build a page object synchronously, without resolving async props.
     * Use this in blocking endpoints with synchronous props only.
     * Throws {@link IllegalStateException} if async props (deferred/optional/cache)
     * are present and would be required.
     *
     * @param component the component name
     * @param props the page props
     * @return the page object
     */
    public PageObject buildSync(String component, Map<String, Object> props) {
        return buildSync(component, props, isCurrentRequestPartial(resolveComponent(component)));
    }

    /**
     * Build a page object synchronously with explicit partial flag.
     */
    public PageObject buildSync(String component, Map<String, Object> props, boolean isPartial) {
        var state = assemble(component, props, isPartial);

        // Check for async props that would need resolution
        checkAsyncProps(state.allProps, state.partialContext);
        checkLivePropsSync(state);

        // Use props as-is without resolving suppliers
        var propsSample = metrics.startPropsResolution();
        var renderedKeys = renderedKeysSnapshot(state);
        var resolvedProps = stripSupplierProps(state.allProps);
        metrics.stopPropsResolution(propsSample, state.resolvedComponent);
        state.livePropsOut = collectLiveProps(
            LivePropRegistry.metadata(), state.resolvedComponent,
            state.renderContext, renderedKeys, resolvedProps);
        return finish(state, resolvedProps);

    }
    private void checkAsyncProps(Map<String, Object> props, PartialReloadProcessor.PartialReloadContext partialContext) {
        var requestedKeys = requestedKeys(partialContext);
        for (var entry : props.entrySet()) {
            if (entry.getValue() instanceof Supplier) {
                var key = entry.getKey();
                if (requestedKeys == null || requestedKeys.contains(key)) {
                    throw new IllegalStateException(
                        "Async prop '" + key + "' requires reactive endpoint. " +
                        "Use inertia.renderAsync() or remove deferred/optional/cache props from synchronous render."
                    );
                }
            }
        }
    }

    private Map<String, Object> stripSupplierProps(Map<String, Object> props) {
        var result = new HashMap<String, Object>();
        for (var entry : props.entrySet()) {
            if (!(entry.getValue() instanceof Supplier)) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    /**
     * Reject live props that a synchronous render cannot resolve: their
     * resolvers are asynchronous, so silently dropping the value would break
     * the wire contract. A plain synchronous value under the same key is
     * accepted.
     */
    private void checkLivePropsSync(Assembly state) {
        for (var key : LivePropRegistry.keys()) {
            if (state.deferredKeys != null && state.deferredKeys.contains(key)) {
                continue;
            }
            if (!LivePropRegistry.isSelected(key, state.resolvedComponent, state.partialContext)) {
                continue;
            }
            if (!state.allProps.containsKey(key) || state.allProps.get(key) instanceof Supplier) {
                throw new IllegalStateException(
                    "Live prop '" + key + "' requires the reactive endpoint. " +
                    "Return inertia.render(...) or provide a synchronous value for the prop.");
            }
        }
    }

    private static java.util.Set<String> renderedKeysSnapshot(Assembly state) {
        if (state.allProps == null) return java.util.Set.of();
        return new java.util.LinkedHashSet<>(state.allProps.keySet());
    }

    /** Filter live metadata for the current matching partial / full render. */
    private static Map<String, io.github.diovamny.inertia.core.model.LivePropMetadata> collectLiveProps(
            Map<String, io.github.diovamny.inertia.core.model.LivePropMetadata> metadata,
            String component,
            RenderContext renderContext,
            Set<String> renderedKeys,
            Map<String, Object> allProps) {
        boolean matchingPartial = renderContext.isPartial();
        Set<String> only = matchingPartial && renderContext.partialData() != null
            ? renderContext.partialData() : Set.of();
        Set<String> except = matchingPartial && renderContext.partialExcept() != null
            ? renderContext.partialExcept() : Set.of();
        var alwaysKeys = new java.util.LinkedHashSet<String>();
        // root-level AlwaysProp keys
        for (var entry : allProps.entrySet()) {
            if (entry.getValue() instanceof AlwaysProp<?>) {
                alwaysKeys.add(entry.getKey());
            }
        }
        return io.github.diovamny.inertia.core.protocol.LivePropMetadataFilter.filter(
            metadata, component, matchingPartial, only, except,
            renderedKeys == null ? Set.of() : renderedKeys, alwaysKeys);
    }

    /** Merge shared deferred groups with the {@code defer(...)} calls chained
     *  after render, preserving shared registration order first. */
    private static Map<String, List<String>> mergeDeferredGroups(
            Map<String, List<String>> shared, Map<String, DeferredPropRegistry.DeferredSpec> chained) {
        var merged = new LinkedHashMap<String, List<String>>();
        if (shared != null) {
            shared.forEach((group, keys) -> merged.put(group, new java.util.ArrayList<>(keys)));
        }
        for (var spec : chained.values()) {
            var members = merged.computeIfAbsent(spec.group(), group -> new java.util.ArrayList<>());
            if (!members.contains(spec.key())) {
                members.add(spec.key());
            }
        }
        return merged;
    }

    private static boolean isChainedDeferredSelected(
            String key, PartialReloadProcessor.PartialReloadContext partialContext) {
        if (partialContext.hasData()) {
            // H09.3: a nested path (`auth.user`) selects the deferred root.
            return io.github.diovamny.inertia.core.protocol.PartialFilter.isSelected(
                key, partialContext.data());
        }
        if (partialContext.hasExcept()) {
            return !partialContext.except().contains(key);
        }
        return false;
    }

    // ... rest of the methods unchanged from original

    /**
     * Drain the flash store and return the flash data delivered to the
     * client as the top-level {@code flash} page key, or {@code null}
     * when there is nothing to deliver.
     *
     * <p>The {@code errors} key is kept in the page props (where the
     * validation machinery consumes it) but excluded from the top-level
     * flash so it never fires the client's {@code flash} event.</p>
     *
     * @param allProps the accumulated page props (mutated in place with
     *                 the drained flash keys, mirroring the legacy flat
     *                 prop contract)
     * @return the top-level flash map, or {@code null} when empty
     */
    private Map<String, Object> resolveFlashData(Map<String, Object> allProps,
            Map<String, Object> preDrainedFlash) {
        Map<String, Object> flashed;
        if (preDrainedFlash != null) {
            flashed = preDrainedFlash;
        } else {
            if (!flashStore.hasData() || isGetVersionMismatch() || isPrecognitionRequest()) {
                return null;
            }
            flashed = flashStore.drain();
        }
        snapshotFlash(flashed);
        if (flashed.isEmpty()) {
            return null;
        }
        var allowed = config.flashKeys()
            .map(java.util.LinkedHashSet::new)
            .orElseGet(java.util.LinkedHashSet::new);
        var projection = io.github.diovamny.inertia.core.protocol.FlashPolicy.project(
            flashed, allowed, config.flashMirrorProps());
        if (projection.flashedErrors() != null && !allProps.containsKey("errors")) {
            allProps.put("errors", AlwaysProp.of(projection.flashedErrors()));
        }
        for (var entry : projection.mirroredProps().entrySet()) {
            allProps.putIfAbsent(entry.getKey(),
                "errors".equals(entry.getKey()) ? AlwaysProp.of(entry.getValue()) : entry.getValue());
        }
        return projection.pageFlash();
    }

    /**
     * Snapshot the flash store when the render call is made, so values stored
     * by the fluent chain after {@code render(...)} (for example
     * {@code render(...).flash(...)}) are delivered with the next page
     * instead of the page being rendered.
     *
     * @return the drained flash data; empty (never {@code null}) when there is
     *         nothing to deliver, so the lazy assembly never re-reads the store
     */
    private Map<String, Object> drainFlashEagerly() {
        if (!flashStore.hasData() || isGetVersionMismatch() || isPrecognitionRequest()) {
            return Map.of();
        }
        var drained = flashStore.drain();
        snapshotFlash(drained);
        return drained;
    }

    private void snapshotFlash(Map<String, Object> flashed) {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            InertiaContextLocals.put(ctx, "inertia-flash-snapshot", flashed);
        }
    }

    private boolean isPrecognitionRequest() {
        var ctx = Vertx.currentContext();
        if (ctx == null) {
            return false;
        }
        var precognition = InertiaContextLocals.get(ctx, "inertia-precognition");
        var fields = InertiaContextLocals.get(ctx, "inertia-precognition-validate-fields");
        return (Boolean.TRUE.equals(precognition) || "true".equalsIgnoreCase(String.valueOf(precognition)))
            && fields != null;
    }

    /** Sentinel for a legitimate null item (Mutiny skips listeners for null). */
    private static final Object NULL_ITEM = new Object() {
        @Override public String toString() { return "null"; }
    };

    /** Sentinel for a rescued failure: the prop must be omitted, not nulled. */
    private static final Object RESCUED_ITEM = new Object() {
        @Override public String toString() { return "rescued"; }
    };

    /**
     * H07.4: cancellation/timeouts are not provider failures. They must not
     * produce a value, a rescue record, or a second subscription.
     */
    private static boolean isCancellation(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof java.util.concurrent.CancellationException
                    || t instanceof java.util.concurrent.TimeoutException
                    || t.getClass().getName().contains("TimeoutException")) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private Uni<Map<String, Object>> resolveSupplierProps(Map<String, Object> props,
            PartialReloadProcessor.PartialReloadContext partialContext, RenderContext renderContext) {
        Uni<Map<String, Object>> result = Uni.createFrom().item(new LinkedHashMap<>(props));
        // `renderContext.isPartial` is true only for a matching partial reload
        // (component match verified by `isCurrentRequestPartial(resolvedComponent)`).
        boolean matchingPartial = renderContext.isPartial();
        var onlyKeys = renderContext.partialData() == null ? Set.<String>of() : renderContext.partialData();
        var exceptKeys = renderContext.partialExcept() == null ? Set.<String>of() : renderContext.partialExcept();
        var reported = java.util.concurrent.ConcurrentHashMap.<String>newKeySet();
        for (var entry : props.entrySet()) {
            if (!(entry.getValue() instanceof Supplier)) {
                continue;
            }
            var key = entry.getKey();
            var supplier = (Supplier<Uni<Object>>) entry.getValue();
            if (!shouldResolveSupplier(key, matchingPartial, onlyKeys, exceptKeys)) {
                // Can't contribute; drop the raw Supplier without invoking it;
                // PartialFilter would discard it, but it must never leak.
                result = result.map(map -> { map.remove(key); return map; });
                continue;
            }
            // Each `chain` closure subscribes exactly once to the supplier's
            // Uni. recoverWithUni handles a rescue candidate; a legitimate
            // null is kept as a null value instead of being reported as a rescue.
            result = result.chain(map -> {
                Uni<Object> uni;
                try {
                    uni = supplier.get();   // returns Uni; evaluation happens on subscribe
                } catch (RuntimeException e) {
                    uni = Uni.createFrom().failure(e);
                }
                if (uni == null) {
                    uni = Uni.createFrom().item(NULL_ITEM);
                }
                return uni
                    .onFailure().recoverWithUni(failure -> {
                        if (isCancellation(failure)) {
                            // H07.4: never turn a cancellation into a rescue.
                            return Uni.createFrom().failure(failure);
                        }
                        if (sharedData.getRescuedProps().contains(key)) {
                            if (reported.add(key)) {
                                LOG.errorf(failure, "Inertia rescued prop <%s> failed; omitting it from the page", key);
                            }
                            sharedData.markActuallyRescued(key);
                            return Uni.createFrom().item(RESCUED_ITEM);
                        }
                        // H07.3: no rescue declared -> propagate to the framework.
                        return Uni.createFrom().failure(failure);
                    })
                    .onItem().ifNull().continueWith(NULL_ITEM)
                    .onItem().invoke(resolved -> {
                        if (resolved == RESCUED_ITEM) {
                            map.remove(key);
                        } else if (resolved == NULL_ITEM) {
                            // H07.1: a valid null is an emitted value; only a
                            // rescued failure removes the key.
                            map.put(key, null);
                        } else {
                            map.put(key, resolveValue(resolved, renderContext, new IdentityHashMap<>(), 0));
                        }
                    })
                    .replaceWith(map);
            });
        }
        return result;
    }

    /** Whether a Supplier-valued prop should actually run for this render. */
    private boolean shouldResolveSupplier(String key, boolean matchingPartial,
            Set<String> onlyKeys, Set<String> exceptKeys) {
        if (!matchingPartial) {
            return true;   // full navigation evaluates everything
        }
        if (exceptKeys.contains(key)) {
            return false;   // except wins over only
        }
        if (!onlyKeys.isEmpty()
                && !io.github.diovamny.inertia.core.protocol.PartialFilter.isSelected(key, onlyKeys)) {
            return false;   // root key not selected (root matching for `key.sub`)
        }
        return true;   // matching partial with no only/except evaluates all eligible
    }

    /** Keys that would survive the current partial filter (for async checks). */
    private java.util.Set<String> requestedKeys(PartialReloadProcessor.PartialReloadContext partialContext) {
        if (partialContext == null) return null;
        if (partialContext.hasData()) return partialContext.data();
        if (partialContext.hasExcept()) {
            var allKeys = new java.util.HashSet<String>();
            allKeys.addAll(sharedData.getAll().keySet());
            allKeys.addAll(sharedData.getOptionalProps().keySet());
            return allKeys.stream()
                .filter(key -> !partialContext.except().contains(key))
                .collect(java.util.stream.Collectors.toSet());
        }
        return null;
    }

    private java.util.Set<String> explicitPartialDataKeys(PartialReloadProcessor.PartialReloadContext partialContext) {
        if (partialContext == null) return null;
        return partialContext.hasData() ? partialContext.data() : null;
    }

    private void assertLivePropCompatibility() {
        var liveKeys = LivePropRegistry.keys();
        if (liveKeys.isEmpty()) {
            return;
        }
        var mergeLike = new java.util.LinkedHashSet<String>();
        mergeLike.addAll(sharedData.getMergePropKeys());
        mergeLike.addAll(sharedData.getPrependPropKeys());
        mergeLike.addAll(sharedData.getDeepMergePropKeys());
        mergeLike.addAll(sharedData.getMatchPropKeys());
        var scrollKeys = new java.util.LinkedHashSet<>(sharedData.getScrollSpecs().keySet());
        io.github.diovamny.inertia.core.protocol.LivePropCompatibility
            .assertAllCompatible(liveKeys, mergeLike, scrollKeys);
    }

    private Map<String, Map<String, Object>> buildScrollProps(List<String> mergeProps,
            List<String> prependProps, List<String> matchPropsOn) {
        var result = new LinkedHashMap<String, Map<String, Object>>();
        var intent = scrollMergeIntent();
        var resetProps = resetProps();
        for (var entry : sharedData.getScrollSpecs().entrySet()) {
            var key = entry.getKey();
            var spec = entry.getValue();
            var metadata = spec.metadata();
            var wrapper = spec.wrapper() != null ? spec.wrapper() : "data";

            var mergePath = wrapper;
            if ("prepend".equals(intent)) {
                prependProps.add(key + "." + mergePath);
            } else {
                mergeProps.add(key + "." + mergePath);
            }

            var matchOn = metadata.get("matchOn");
            if (matchOn instanceof String s) {
                matchPropsOn.add(key + "." + mergePath + "." + s);
            } else if (matchOn instanceof List<?> list) {
                for (var p : list) {
                    matchPropsOn.add(key + "." + mergePath + "." + p);
                }
            }

            var clean = new LinkedHashMap<String, Object>();
            for (var name : List.of("previousPage", "nextPage", "currentPage", "pageName")) {
                if (metadata.containsKey(name)) {
                    clean.put(name, metadata.get(name));
                }
            }
            clean.put("reset", resetProps.contains(key));
            result.put(key, java.util.Collections.unmodifiableMap(clean));
        }
        return java.util.Collections.unmodifiableMap(result);
    }

    private java.util.Set<String> resetProps() {
        var ctx = Vertx.currentContext();
        if (ctx == null) return java.util.Set.of();
        var raw = (String) InertiaContextLocals.get(ctx, "inertia-reset");
        // CSV parsing lives in inertia-core (MergeLabels).
        return translatePaths(io.github.diovamny.inertia.core.protocol.MergeLabels.resetSet(raw));
    }

    private void wrapScrollPropValues(Map<String, Object> allProps) {
        if (!sharedData.hasScrollProps()) return;
        for (var entry : sharedData.getScrollSpecs().entrySet()) {
            var spec = entry.getValue();
            if (spec.value() != null) {
                allProps.put(entry.getKey(), spec.value());
            }
        }
    }

    private String scrollMergeIntent() {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var intent = (String) InertiaContextLocals.get(ctx, "inertia-scroll-merge-intent");
            if (intent != null) return intent;
        }
        return null;
    }

    private Map<String, Object> instanceProps() {
        var ctx = Vertx.currentContext();
        if (ctx == null) return Map.of();
        var instance = InertiaContextLocals.get(ctx, "inertia-instance-props");
        if (instance == null) return Map.of();
        try {
            var info = java.beans.Introspector.getBeanInfo(instance.getClass(), Object.class);
            var result = new LinkedHashMap<String, Object>();
            for (var descriptor : info.getPropertyDescriptors()) {
                var method = descriptor.getReadMethod();
                if (method == null || method.getParameterCount() != 0) continue;
                var value = method.invoke(instance);
                if (value == null) continue;
                result.put(descriptor.getName(), value);
            }
            return result;
        } catch (Exception e) {
            return Map.of();
        }
    }

    private boolean isGetVersionMismatch() {
        var ctx = Vertx.currentContext();
        if (ctx == null) return false;
        if (!InertiaContextLocals.isTrue(ctx, "inertia-request")) return false;
        var method = (String) InertiaContextLocals.get(ctx, "request-method");
        var clientVersion = (String) InertiaContextLocals.get(ctx, "inertia-version");
        // Staleness decided in inertia-core (VersionPolicy); prefetches now
        // also get 409 when stale, and the client decides what to do with a
        // background response.
        return io.github.diovamny.inertia.core.protocol.VersionPolicy.isStale(
            method, clientVersion, versionProvider.getVersion(),
            config.versionRequireClientHeader());
    }

    private java.util.Set<String> exceptOncePropKeys() {
        var ctx = Vertx.currentContext();
        if (ctx == null) return java.util.Set.of();
        var raw = (String) InertiaContextLocals.get(ctx, "inertia-except-once-props");
        // CSV parsing lives in inertia-core (MergeLabels).
        return translatePaths(io.github.diovamny.inertia.core.protocol.MergeLabels.resetSet(raw));
    }

    private void mergeFlashed(Map<String, Object> target, Map<String, Object> flashed) {
        for (var entry : flashed.entrySet()) {
            var value = entry.getValue();
            target.put(entry.getKey(), "errors".equals(entry.getKey()) ? AlwaysProp.of(value) : value);
        }
    }

    private Map<String, Object> resolveErrors() {
        var ctx = Vertx.currentContext();
        if (ctx == null) return Map.of();

        var errorBag = (String) InertiaContextLocals.get(ctx, "inertia-error-bag");
        var rawErrors = (Map<String, Object>) InertiaContextLocals.get(ctx, "inertia-validation-errors");
        if (rawErrors == null || rawErrors.isEmpty()) {
            return Map.of();
        }

        if (errorBag != null && !errorBag.isBlank()) {
            return Map.of(errorBag, rawErrors);
        }
        return rawErrors;
    }

    /**
     * Publish collected server head tags as the {@code head} prop when
     * {@code inertia.server-head=true}. Never overwrites an explicit
     * {@code head} prop and tolerates a missing builder (direct unit-test
     * construction without CDI).
     */
    private Map<String, Object> withServerHead(Map<String, Object> props) {
        if (headBuilder == null || !config.serverHead() || headBuilder.isEmpty()) {
            return props;
        }
        if (props.containsKey("head")) {
            return props;
        }
        var copy = new LinkedHashMap<>(props);
        copy.put("head", headBuilder.toHtmlList());
        return copy;
    }

    private static Map<String, Object> copyOfNullTolerant(Map<String, Object> source) {
        var copy = new HashMap<String, Object>();
        if (source != null) {
            copy.putAll(source);
        }
        return java.util.Collections.unmodifiableMap(copy);
    }

    private String resolveComponent(String component) {
        if (componentTransformer != null && componentTransformer.isResolvable()) {
            var transformed = componentTransformer.get().transform(component);
            if (transformed != null && !transformed.isBlank()) {
                return transformed;
            }
        }
        return component != null && !component.isBlank() ? component : "Index";
    }

    private String resolveUrl(String url) {
        if (url == null || urlResolver == null || !urlResolver.isResolvable()) {
            return url;
        }
        var resolved = urlResolver.get().resolve(url);
        return resolved != null && !resolved.isBlank() ? resolved : url;
    }

    private String currentUrl() {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var uri = InertiaContextLocals.get(ctx, "request-uri");
            if (uri != null) return (String) uri;
        }
        var request = resolveRequest();
        if (request != null) {
            var uri = request.uri();
            if (uri != null) return uri;
        }
        return "/";
    }

    private PartialReloadProcessor.PartialReloadContext buildPartialReloadContext() {
        var ctx = Vertx.currentContext();
        if (ctx == null) {
            var request = resolveRequest();
            return buildPartialReloadFromRequest(request);
        }

        var component = (String) InertiaContextLocals.get(ctx, "inertia-partial-component");
        if (component != null) {
            var dataStr = (String) InertiaContextLocals.get(ctx, "inertia-partial-data");
            var exceptStr = (String) InertiaContextLocals.get(ctx, "inertia-partial-except");
            var resetStr = (String) InertiaContextLocals.get(ctx, "inertia-reset");

            return new PartialReloadProcessor.PartialReloadContext(
                component,
                translatePaths(splitToSet(dataStr)),
                translatePaths(splitToSet(exceptStr)),
                translatePaths(splitToSet(resetStr))
            );
        }

        return buildPartialReloadFromRequest(resolveRequest());
    }

    /** Fallback for unit tests that run without a Vert.x context. Production
     *  always has a context and reads the mapper from its locals. */
    private io.github.diovamny.inertia.core.protocol.PropPathMapper unitTestMapper;

    /** Translate public selection paths into internal paths (H05). */
    private Set<String> translatePaths(Set<String> paths) {
        if (paths.isEmpty()) {
            return paths;
        }
        var ctx = Vertx.currentContext();
        Object mapper = ctx == null ? unitTestMapper
            : InertiaContextLocals.get(ctx, "inertia-prop-path-mapper");
        if (mapper instanceof io.github.diovamny.inertia.core.protocol.PropPathMapper pathMapper) {
            return pathMapper.toInternal(paths);
        }
        return paths;
    }

    /** All declared paths for this request, including unresolved suppliers. */
    private java.util.Set<String> collectPropDeclarations(Map<String, Object> props) {
        var declared = new LinkedHashSet<String>();
        if (props != null) {
            collectMapPaths(props, "", declared, 0);
        }
        declared.addAll(sharedData.getMergePropKeys());
        declared.addAll(sharedData.getPrependPropKeys());
        declared.addAll(sharedData.getDeepMergePropKeys());
        declared.addAll(sharedData.getMatchPropKeys());
        declared.addAll(sharedData.getSharedKeys());
        declared.addAll(sharedData.getRescuedProps());
        declared.addAll(sharedData.getScrollSpecs().keySet());
        declared.addAll(DeferredPropRegistry.entries().keySet());
        for (var names : sharedData.getDeferredPropGroups().values()) {
            declared.addAll(names);
        }
        for (var entry : sharedData.getOptionalProps().entrySet()) {
            declared.add(entry.getKey());
        }
        for (var entry : oncePropRegistry.metadata().entrySet()) {
            declared.add(entry.getKey());
            if (entry.getValue().prop() != null) {
                declared.add(entry.getValue().prop());
            }
        }
        declared.addAll(LivePropRegistry.keys());
        return declared;
    }

    private void collectMapPaths(Map<String, Object> map, String prefix, java.util.Set<String> out, int depth) {
        if (depth > 4) {
            return;
        }
        for (var entry : map.entrySet()) {
            var key = entry.getKey();
            out.add(key);
            var path = prefix.isEmpty() ? key : prefix + "." + key;
            if (entry.getValue() instanceof Map<?, ?> nested) {
                for (var child : nested.keySet()) {
                    out.add(path + "." + child);
                }
                if (depth < 2) {
                    @SuppressWarnings("unchecked")
                    var cast = (Map<String, Object>) nested;
                    collectMapPaths(cast, path, out, depth + 1);
                }
            }
        }
    }

    /**
     * Split a comma-separated header value into a deduplicated set of
     * trimmed, non-blank keys.
     *
     * <p>Inertia 3.x sends {@code X-Inertia-Partial-Data} as
     * {@code only.concat(reset).join(",")}, so the same key can appear more
     * than once; {@link Set#of(Object...)} would reject the duplicates.</p>
     *
     * @param raw the raw header value, or {@code null}
     * @return a set of keys; never contains duplicates or blank entries
     */
    private static Set<String> splitToSet(String raw) {
        // CSV parsing lives in inertia-core (PartialFilter).
        return io.github.diovamny.inertia.core.protocol.PartialFilter.parseCsv(raw);
    }

    private PartialReloadProcessor.PartialReloadContext buildPartialReloadFromRequest(HttpServerRequest request) {
        if (request == null) return null;
        var component = request.getHeader("X-Inertia-Partial-Component");
        if (component == null) return null;

        var dataStr = request.getHeader("X-Inertia-Partial-Data");
        var exceptStr = request.getHeader("X-Inertia-Partial-Except");
        var resetStr = request.getHeader("X-Inertia-Reset");

        return new PartialReloadProcessor.PartialReloadContext(
            component,
            translatePaths(splitToSet(dataStr)),
            translatePaths(splitToSet(exceptStr)),
            translatePaths(splitToSet(resetStr))
        );
    }

    private boolean isCurrentRequestPartial(String resolvedComponent) {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var component = InertiaContextLocals.get(ctx, "inertia-partial-component");
            if (component != null) {
                return io.github.diovamny.inertia.core.protocol.PartialFilter.matchesComponent(
                    String.valueOf(component), resolvedComponent);
            }
        }
        var request = resolveRequest();
        if (request != null) {
            var header = request.getHeader("X-Inertia-Partial-Component");
            if (header != null) {
                return io.github.diovamny.inertia.core.protocol.PartialFilter.matchesComponent(
                    header, resolvedComponent);
            }
        }
        return false;
    }

    private boolean encryptHistory() {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var val = InertiaContextLocals.get(ctx, "inertia-encrypt-history");
            if (val != null) return Boolean.TRUE.equals(val);
        }
        return config.encryptHistory();
    }

    private boolean clearHistory() {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var val = InertiaContextLocals.get(ctx, "inertia-clear-history");
            if (val != null) return Boolean.TRUE.equals(val);
        }
        return config.clearHistory();
    }

    private boolean preserveFragment() {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var val = InertiaContextLocals.get(ctx, "inertia-preserve-fragment");
            if (val != null) {
                return Boolean.TRUE.equals(val);
            }
        }
        var session = session();
        if (session != null) {
            var stored = session.get(PageObjectBuilder.SESSION_PRESERVE_FRAGMENT);
            if (Boolean.TRUE.equals(stored)) {
                session.remove(PageObjectBuilder.SESSION_PRESERVE_FRAGMENT);
                return true;
            }
        }
        return false;
    }

    private Boolean preserveBigIntegers() {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var val = InertiaContextLocals.get(ctx, "inertia-preserve-bigint");
            if (val instanceof Boolean flag) {
                return flag;
            }
        }
        return null;
    }

    private io.vertx.ext.web.Session session() {
        // Hardened resolution (M7): never trust worker-thread ctx locals.
        var rc = InertiaContextLocals.routingContext(Vertx.currentContext());
        if (rc != null) {
            return rc.session();
        }
        try {
            var routingContext = currentVertxRequest.getCurrent();
            if (routingContext != null) {
                return routingContext.session();
            }
        } catch (Exception ignored) {
            // no active request
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private PageObject expandDotNotation(PageObject page) {
        var props = page.props();
        boolean hasDotted = props.keySet().stream().anyMatch(k -> k != null && k.contains("."));
        if (!hasDotted) return page;

        var expanded = new LinkedHashMap<String, Object>();
        for (var entry : props.entrySet()) {
            var key = entry.getKey();
            var value = entry.getValue();
            if (key != null && key.contains(".")) {
                var parts = key.split("\\.");
                Map<String, Object> current = expanded;
                for (int i = 0; i < parts.length - 1; i++) {
                    var part = parts[i];
                    var existing = current.get(part);
                    Map<String, Object> next;
                    if (existing instanceof Map<?, ?> map) {
                        next = new LinkedHashMap<>();
                        map.forEach((k, v) -> next.put(String.valueOf(k), v));
                    } else {
                        next = new LinkedHashMap<>();
                    }
                    current.put(part, next);
                    current = next;
                }
                current.put(parts[parts.length - 1], value);
            } else {
                var existing = expanded.get(key);
                if (existing instanceof Map<?, ?> map && value instanceof Map<?, ?> vmap) {
                    var merged = new LinkedHashMap<String, Object>();
                    map.forEach((k, v) -> merged.put(String.valueOf(k), v));
                    vmap.forEach((k, v) -> merged.put(String.valueOf(k), v));
                    expanded.put(key, merged);
                } else {
                    expanded.put(key, value);
                }
            }
        }
        return page.withProps(copyOfNullTolerant(expanded));
    }

    private PageObject unwrapAlwaysProps(PageObject page) {
        var props = page.props();
        boolean hasWrapped = props.values().stream().anyMatch(v -> v instanceof AlwaysProp);
        if (!hasWrapped) return page;

        var unwrapped = new HashMap<String, Object>();
        for (var entry : props.entrySet()) {
            var value = entry.getValue();
            unwrapped.put(entry.getKey(), value instanceof AlwaysProp<?> a ? a.value() : value);
        }
        return page.withProps(copyOfNullTolerant(unwrapped));
    }

    private HttpServerRequest resolveRequest() {
        try {
            var routingContext = currentVertxRequest.getCurrent();
            if (routingContext != null) {
                return routingContext.request();
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    public RenderContext createRenderContext(String component) {
        var resolvedComponent = resolveComponent(component);
        var partialContext = buildPartialReloadContext();
        boolean isPartial = isCurrentRequestPartial(resolvedComponent);
        return createRenderContext(resolvedComponent, isPartial, partialContext);
    }

    private RenderContext createRenderContext(String component, boolean isPartial, PartialReloadProcessor.PartialReloadContext partialContext) {
        String url = resolveUrl(currentUrl());
        Set<String> partialData = (isPartial && partialContext != null && partialContext.hasData())
            ? partialContext.data() : Set.of();
        Set<String> partialExcept = (isPartial && partialContext != null && partialContext.hasExcept())
            ? partialContext.except() : Set.of();
        return new RenderContext(component, url, isPartial, partialData, partialExcept);
    }

    private void injectSharedProviders(Map<String, Object> props, RenderContext renderContext) {
        for (var provider : sharedData.getSharedProviders()) {
            // H02.3: skip keyed providers whose keys are all already declared.
            if (provider instanceof io.github.diovamny.inertia.core.spi.KeyedSharedProvider keyed
                    && keyed.declaredKeys() != null
                    && !keyed.declaredKeys().isEmpty()
                    && keyed.declaredKeys().stream().allMatch(props::containsKey)) {
                continue;
            }
            try {
                var provided = provider.toInertiaProperties(renderContext);
                if (provided != null) {
                    var contributed = new java.util.ArrayList<String>();
                    provided.forEach((k, v) -> {
                        if (!props.containsKey(k)) {
                            props.put(k, v);
                            contributed.add(k);
                        }
                    });
                    // H02.4: only keys actually contributed are public shared roots.
                    sharedData.addSharedKeys(contributed);
                }
            } catch (Exception e) {
                LOG.warn("Inertia shared provider failed; skipping its props", e);
            }
        }
    }

    private static final int MAX_RESOLUTION_DEPTH = 64;

    private Map<String, Object> resolvePropertyProviders(Map<String, Object> props, RenderContext renderContext) {
        if (props == null) {
            return new HashMap<>();
        }
        return resolveMap(props, renderContext, new IdentityHashMap<>(), 0);
    }

    /**
     * H07.2: report a rescued failure once to the server log (never to the
     * page payload) so it is diagnosed without leaking internals.
     */
    private void reportRescuedFailure(String key, RuntimeException failure) {
        var ctxKey = "inertia-rescued-reported";
        var ctx = Vertx.currentContext();
        var stored = InertiaContextLocals.get(ctx, ctxKey);
        java.util.Set<String> reported;
        if (stored instanceof java.util.Set<?> existing) {
            reported = (java.util.Set<String>) existing;
        } else {
            reported = new java.util.LinkedHashSet<>();
            InertiaContextLocals.put(ctx, ctxKey, reported);
        }
        if (reported.add(key)) {
            LOG.errorf(failure, "Inertia rescued prop <%s> failed; omitting it from the page", key);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> resolveMap(Map<String, Object> props, RenderContext renderContext,
            IdentityHashMap<Object, Boolean> visiting, int depth) {
        var resolved = new HashMap<String, Object>();
        if (props.isEmpty() || !begin(visiting, props)) {
            return resolved;
        }
        try {
            for (var entry : props.entrySet()) {
                var key = entry.getKey();
                try {
                    resolved.put(key, resolveValue(entry.getValue(), renderContext, visiting, depth + 1));
                } catch (RuntimeException failure) {
                    // H07.2: un proveedor rescatado se omite y se registra; sin
                    // rescate, el fallo se propaga al manejador del framework.
                    if (sharedData.getRescuedProps().contains(key)) {
                        reportRescuedFailure(key, failure);
                        sharedData.markActuallyRescued(key);
                    } else {
                        throw failure;
                    }
                }
            }
        } finally {
            visiting.remove(props);
        }
        return resolved;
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
                // H07.3: a failure without rescue propagates to the framework.
                Map<String, Object> provided = provider.toInertiaProperties(renderContext);
                return provided == null ? null : resolveMap(provided, renderContext, visiting, depth + 1);
            } finally {
                visiting.remove(provider);
            }
        }
        if (value instanceof Map<?, ?> map) {
            return resolveMap((Map<String, Object>) map, renderContext, visiting, depth + 1);
        }
        if (value instanceof Iterable<?> iterable) {
            if (!begin(visiting, iterable)) {
                return null;
            }
            try {
                var list = new java.util.ArrayList<Object>();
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
        return value;
    }

    private boolean begin(IdentityHashMap<Object, Boolean> visiting, Object value) {
        if (visiting.put(value, Boolean.TRUE) != null) {
            LOG.warn("Cyclic Inertia props graph detected; substituting null");
            return false;
        }
        return true;
    }
}
