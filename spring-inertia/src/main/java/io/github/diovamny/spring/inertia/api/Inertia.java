package io.github.diovamny.spring.inertia.api;

import java.time.Duration;
import java.util.Map;
import java.util.function.Supplier;
import io.github.diovamny.inertia.core.head.HeadBuilder;
import io.github.diovamny.inertia.core.model.DeferredProp;
import io.github.diovamny.inertia.core.model.LivePropListener;
import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.spring.inertia.spi.ErrorMapper;

/**
 * The Inertia facade: the entry point injected into controllers.
 *
 * <p>Synchronous counterpart of the Quarkus adapter ({@code io.github.diovamny.
 * quarkus.inertia.api.Inertia}): every method returns plain values and the
 * resolvers are plain {@link Supplier}s, so Spring MVC controllers can
 * {@code return inertia.render(...)} directly.</p>
 *
 * <p>All methods are bound to the current request; the implementation is a
 * request-scoped proxy, so {@code Inertia} can be injected as a singleton
 * field of any controller.</p>
 */
public interface Inertia {

    /**
     * Render an Inertia page auto-resolving the component name by convention.
     *
     * @return the response
     */
    Object render();

    /**
     * Render an Inertia page with props, auto-resolving the component name by convention.
     *
     * @param props the page props
     * @return the response
     */
    Object render(Map<String, Object> props);

    /**
     * Render an Inertia page with an explicit component and empty props.
     *
     * @param component the frontend component name
     * @return the response
     */
    Object render(String component);

    /**
     * Render an Inertia page.
     *
     * @param component the frontend component name
     * @param props     the page props (may be {@code null})
     * @return the JSON response, or the HTML document for non-Inertia visits
     */
    Object render(String component, Map<String, Object> props);

    /**
     * Render an Inertia page auto-resolving the component name by convention,
     * resolving properties from a {@link ProvidesInertiaProperties} instance.
     *
     * @param provider the property provider
     * @return the response
     */
    Object render(ProvidesInertiaProperties provider);

    /**
     * Render an Inertia page resolving properties from a {@link ProvidesInertiaProperties} instance.
     *
     * @param component the frontend component name
     * @param provider  the property provider
     * @return the response
     */
    Object render(String component, ProvidesInertiaProperties provider);

    /**
     * Render an Inertia page resolving properties from a {@link ProvidesInertiaProperties} instance
     * with extra metadata.
     *
     * @param component the frontend component name
     * @param provider  the property provider
     * @param meta      extra page metadata
     * @return the response
     */
    Object render(String component, ProvidesInertiaProperties provider, Map<String, Object> meta);

    /**
     * Render an Inertia page with additional metadata.
     *
     * @param component the frontend component name
     * @param props     the page props (may be {@code null})
     * @param meta      extra page metadata
     * @return the response
     */
    Object render(String component, Map<String, Object> props, Map<String, Object> meta);

    /**
     * Set data for the root HTML template that is NOT included in the page props.
     * Used for SEO meta tags, analytics tokens, or layout variables only
     * needed server-side in the HTML template.
     *
     * @param key   the view data key (injected into __VIEW_KEY__ placeholder)
     * @param value the value
     */
    void viewData(String key, Object value);

    /**
     * Set multiple root HTML template data entries at once.
     *
     * @param data map of view data entries
     */
    void viewData(Map<String, Object> data);

    /**
     * Build a custom response for an already-assembled page object.
     *
     * @param page   the page object
     * @param status the HTTP status of the response
     * @return the JSON response
     */
    InertiaResponse with(PageObject page, int status);

    /**
     * Redirect to a URL.
     *
     * @param url the target URL
     * @return the redirect response
     */
    InertiaRedirect redirect(String url);

    /**
     * Redirect to a URL, optionally forcing a full page load.
     *
     * @param url      the target URL
     * @param fullPage force a full page load (no client-side navigation)
     * @return the redirect response
     */
    InertiaRedirect redirect(String url, boolean fullPage);

    /**
     * Redirect back to the referer, defaulting to {@code /}.
     *
     * @return the redirect response
     */
    InertiaRedirect back();

    /**
     * Redirect back to the referer with a fallback URL.
     *
     * @param fallback used when no referer is present
     * @return the redirect response
     */
    InertiaRedirect back(String fallback);

    /**
     * Redirect back to the referer with the given status and headers.
     *
     * @param status  the HTTP status
     * @param headers extra response headers
     * @return the redirect response
     */
    InertiaRedirect back(int status, Map<String, String> headers);

    /**
     * Redirect back to the referer (or fallback) with the given status and
     * headers.
     *
     * @param status   the HTTP status
     * @param headers  extra response headers
     * @param fallback used when no referer is present
     * @return the redirect response
     */
    InertiaRedirect back(int status, Map<String, String> headers, String fallback);

    /**
     * Force a full page load to the given URL.
     *
     * @param url the target URL
     * @return the redirect response
     */
    InertiaRedirect location(String url);

    /**
     * Flash a value into the next page.
     *
     * @param key   the flash key
     * @param value the value
     */
    void flash(String key, Object value);

    /**
     * Remove one or several pending flash values without consuming the others
     * and without touching validation errors, which live in
     * {@code page.props.errors} rather than in the flash store.
     *
     * @param keys the flash keys to remove
     */
    void forgetFlashed(String... keys);

    /**
     * Set a shared prop: injected into every page of the visit.
     *
     * @param key   the prop key
     * @param value the value
     * @return the value, so it can be returned from helpers
     */
    Object share(String key, Object value);

    /**
     * Set several shared props at once.
     *
     * @param values the entries
     * @return the values map
     */
    Object share(Map<String, Object> values);

    /**
     * Set a shared prop provider: resolved dynamically during rendering into the page props.
     *
     * @param provider the property provider
     * @return the provider instance
     */
    Object share(ProvidesInertiaProperties provider);

    /**
     * Read a shared prop.
     *
     * @param key the prop key
     * @return the value or {@code null}
     */
    Object shared(String key);

    /**
     * Read a shared prop with a fallback default.
     *
     * @param key          the prop key
     * @param defaultValue fallback default when absent
     * @return the value or defaultValue
     */
    Object shared(String key, Object defaultValue);

    /**
     * Flush all standard shared props for the current request.
     * "Always" props are preserved.
     */
    void flushShared();

    /**
     * Render a typed page result through the regular pipeline.
     *
     * @param result the typed page request
     * @return the render response (chainable when JSON)
     */
    Object render(io.github.diovamny.inertia.core.result.InertiaPageResult result);

    /**
     * Redirect from a typed redirect result.
     *
     * @param result the typed redirect request
     * @return the redirect response
     */
    InertiaRedirect redirect(io.github.diovamny.inertia.core.result.InertiaRedirectResult result);

    /**
     * Answer an external location from a typed location result.
     *
     * @param result the typed location request
     * @return the location response
     */
    InertiaRedirect location(io.github.diovamny.inertia.core.result.InertiaLocationResult result);

    /**
     * The per-request server head builder. Collect {@code title},
     * {@code meta}, {@code property} and {@code link} tags here; when
     * {@code inertia.server-head=true} they are published as the
     * {@code head} page prop for the frontend {@code Head} component.
     *
     * @return the request-scoped head builder
     */
    HeadBuilder head();

    /**
     * Register an "always" prop: included in every page, immune to partial
     * reloads and shared-prop flushes.
     *
     * @param key   the prop key
     * @param value the value
     * @return the value, so it can be returned from helpers
     */
    Object always(String key, Object value);

    /**
     * Register several "always" props at once.
     *
     * @param values the entries
     * @return the values map
     */
    Object always(Map<String, Object> values);

    /**
     * Register a deferred prop: excluded from the page until the client
     * performs a partial reload of its group.
     *
     * @param group    the deferred group name
     * @param name     the prop name
     * @param resolver produces the prop value on partial reload
     * @return the prop name
     */
    String deferred(String group, String name, Supplier<Object> resolver);

    /**
     * Register several deferred props at once.
     *
     * @param props name-to-prop registrations
     * @return the props map
     */
    Object deferred(Map<String, DeferredProp<Object>> props);

    /**
     * Register a live prop: included in the page and broadcast metadata so
     * the client can refresh it when one of the given events fires.
     *
     * <p>On a full visit the resolver produces the initial value. On a
     * partial reload the resolver runs only when the prop is selected through
     * {@code X-Inertia-Partial-Data}/{@code X-Inertia-Partial-Except}.</p>
     *
     * @param key       the prop name
     * @param resolver  produces the current value
     * @param listeners channels and events that trigger live updates
     */
    void live(String key, Supplier<Object> resolver, LivePropListener... listeners);

    /**
     * Register a live prop with a minimum update interval.
     *
     * @param key        the prop name
     * @param resolver   produces the current value
     * @param throttleMs minimum interval in milliseconds between updates
     * @param listeners  channels and events that trigger live updates
     */
    void live(String key, Supplier<Object> resolver, int throttleMs, LivePropListener... listeners);

    /**
     * Register a once-prop: rendered by the client only once per session.
     *
     * @param key   the prop key
     * @param value the value
     * @return the value, so it can be returned from helpers
     */
    Object once(String key, Object value);

    /**
     * Register a once-prop with an expiry.
     *
     * @param key   the prop key
     * @param value the value
     * @param ttl   how long the client may display it
     * @return the value, so it can be returned from helpers
     */
    Object once(String key, Object value, Duration ttl);

    /**
     * Register a once-prop whose client-side tracking key differs from the
     * prop name.
     *
     * <p>The client remembers the prop under {@code customKey}, so several
     * props can share one "already shown" entry.</p>
     *
     * @param key       the prop key
     * @param value     the value
     * @param customKey the tracking key sent to the client
     * @return the value, so it can be returned from helpers
     */
    Object once(String key, Object value, String customKey);

    /**
     * Register a once-prop with a custom tracking key and an expiry.
     *
     * @param key       the prop key
     * @param value     the value
     * @param customKey the tracking key sent to the client
     * @param ttl       how long the client may display it
     * @return the value, so it can be returned from helpers
     */
    Object once(String key, Object value, String customKey, Duration ttl);

    /**
     * Register a mergeable prop.
     *
     * @param key   the prop key
     * @param value the value
     * @return the value, so it can be returned from helpers
     */
    Object merge(String key, Object value);

    /**
     * Register a mergeable prop with a merge rule.
     *
     * @param key   the prop key
     * @param value the value
     * @param rule  {@code merge}, {@code prepend} or {@code deepMerge}
     * @return the value, so it can be returned from helpers
     */
    Object merge(String key, Object value, MergeRule rule);

    /**
     * Register several mergeable props with a shared rule.
     *
     * @param values the entries
     * @param rule   the merge rule
     * @return the values map
     */
    Object merge(Map<String, Object> values, MergeRule rule);

    /**
     * Register a mergeable prop with a merge rule and list-matching fields.
     *
     * @param key     the prop key
     * @param value   the value
     * @param rule    the merge rule
     * @param matchOn dot-notation fields (relative to the prop) used by the
     *                client to match list elements during the merge
     * @return the value, so it can be returned from helpers
     */
    Object merge(String key, Object value, MergeRule rule, String... matchOn);

    /**
     * Start an explicit per-path merge plan (Inertia {@code append} parity).
     *
     * <pre>{@code
     * inertia.mergeable("posts", posts).append("data").prepend("pinned").matchOn("data.id").value()
     * }</pre>
     *
     * @param key   the prop key
     * @param value the value
     * @return bound builder; call {@code value()} to register and receive the value
     */
    io.github.diovamny.inertia.core.model.MergeableBuilder mergeable(String key, Object value);

    /**
     * Apply a prebuilt {@link io.github.diovamny.inertia.core.model.MergePlan}.
     *
     * @param plan the plan
     * @return the plan value, so it can be returned from helpers
     */
    Object applyMergePlan(io.github.diovamny.inertia.core.model.MergePlan plan);

    /**
     * Wrap a raw JSON document to be embedded verbatim in the page props.
     *
     * @param json the JSON document
     * @return the wrapper
     */
    Object rawJson(String json);

    /**
     * Resolve a prop lazily and only include it when it is explicitly
     * requested through a partial reload (i.e. when the key is listed in the
     * {@code only} option of a partial reload of the page). On full visits
     * and unrequested partial reloads the prop is omitted.
     *
     * @param key      the prop key (as used by the client in the partial
     *                 reload {@code only} list)
     * @param callback the resolver
     * @return the resolved value, or a skip marker when the prop should be
     *         omitted
     */
    Object optional(String key, Supplier<Object> callback);

    /**
     * Cache a prop computation server-side.
     *
     * @param key      the cache key
     * @param resolver lazily evaluated on cache miss
     * @return a lazy wrapper resolving through the cache
     */
    Object cached(String key, Supplier<Object> resolver);

    /**
     * Cache a prop computation server-side with a TTL.
     *
     * @param key      the cache key
     * @param ttl      time-to-live
     * @param resolver lazily evaluated on cache miss
     * @return a lazy wrapper resolving through the cache
     */
    Object cached(String key, Duration ttl, Supplier<Object> resolver);

    /**
     * Override the asset version for the current visit.
     *
     * @param version the version string
     */
    void setVersion(String version);

    /**
     * Disable asset-version tracking for the current visit: the page reports
     * no version and the client is never answered with a {@code 409}.
     *
     * <p>Use this mode when the deployment cannot compute a stable version.
     * It is off by default because it silently disables the stale-client
     * reload that a version otherwise provides.</p>
     */
    void clearVersion();

    /**
     * Enable history-state encryption for the current visit.
     *
     * @param encrypt {@code true} to encrypt history state
     */
    void setEncryptHistory(boolean encrypt);

    /**
     * Clear the client history on the next visit.
     *
     * @param clear {@code true} to clear history
     */
    void setClearHistory(boolean clear);

    /**
     * Enable snake_case-to-camelCase prop conversion for the current visit.
     *
     * @param camelize {@code true} to convert the prop keys
     */
    void setCamelizeProps(boolean camelize);

    /**
     * Attach an error mapper for exceptions raised later in the visit.
     *
     * @param mapper the mapper
     */
    void handleErrorUsing(ErrorMapper mapper);

    /**
     * Register a prop as "rescued".
     *
     * <p>When a deferred (or cached) resolver for the prop fails or returns
     * {@code null}, the prop is omitted from the page and marked as rescued in
     * the {@code rescuedProps} metadata, so the frontend can render its
     * rescue slot instead of failing the visit.</p>
     *
     * @param key the prop name
     */
    void rescue(String key);

    /**
     * Register a scroll prop with only metadata.
     *
     * <p>Scroll props (Laravel's {@code Inertia::scroll()}) let the client
     * restore and merge paginated data across partial reloads (InfiniteScroll
     * component).</p>
     *
     * @param key      the prop name
     * @param metadata the scroll metadata (e.g. {@code previousPage},
     *                 {@code nextPage}, {@code currentPage}, {@code pageName},
     *                 {@code matchOn})
     */
    void scroll(String key, Map<String, Object> metadata);

    /**
     * Register a scroll prop with a value and metadata.
     *
     * @param key      the prop name
     * @param value    the prop value
     * @param metadata the scroll metadata
     * @see #scroll(String, Map)
     */
    void scroll(String key, Object value, Map<String, Object> metadata);

    /**
     * Remember a scroll prop: its position is preserved between visits.
     *
     * @param key   the prop key
     * @param value the value
     * @return the value, so it can be returned from helpers
     */
    Object rememberScrollProp(String key, Object value);

    /**
     * Request the client to preserve the URL fragment during the current
     * visit.
     *
     * @param preserve whether the URL fragment should be preserved
     */
    void preserveFragment(boolean preserve);

    /**
     * Preserve 64-bit integer precision for the current response only,
     * overriding the global {@code inertia.bigint-enabled} setting. Unsafe
     * values then travel as {@code {"$bigint":"..."}} markers and the page
     * carries {@code preserveBigIntegers: true} so the client revives them
     * as native {@code BigInt}.
     *
     * @param preserve {@code true} to opt in, {@code false} to opt out
     */
    void preserveBigIntegers(boolean preserve);

    /**
     * Preserve 64-bit integer precision for the current response only
     * (alias of {@code preserveBigIntegers(true)}).
     */
    default void preserveBigIntegers() {
        preserveBigIntegers(true);
    }

    /**
     * Merge rules for {@link #merge(String, Object, MergeRule)}.
     */
    enum MergeRule {
        /** Merge previous and current values (lists and maps). */
        MERGE,
        /** Prepend previous values (lists). */
        PREPEND,
        /** Deep-merge previous and current maps. */
        DEEP_MERGE
    }
}
