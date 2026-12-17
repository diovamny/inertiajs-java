package io.github.diovamny.quarkus.inertia.renderer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.enterprise.inject.Instance;
import io.quarkus.qute.Engine;
import io.quarkus.qute.Location;
import io.quarkus.qute.RawString;
import io.quarkus.qute.Template;
import io.smallrye.mutiny.Uni;
import org.jboss.logging.Logger;

import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.quarkus.inertia.qute.QuteSerializer;
import io.github.diovamny.inertia.core.spi.NonceProvider;
import io.github.diovamny.inertia.core.security.SafeJsonEncoder;

/**
 * Renders the full HTML document for non-Inertia requests by injecting the
 * serialized page object into the root template (Inertia v3 pure bootstrap:
 * {@code <div id="app">} carries no payload; the page object travels exactly
 * once in {@code <script type="application/json" data-page="app">}).
 * Default implementation uses fast placeholder replacement (no Qute required).
 * Qute support is optional and enabled via {@code inertia.use-qute=true}.
 */
@ApplicationScoped
public class HtmlRenderer {

    private static final Logger LOG = Logger.getLogger(HtmlRenderer.class);

    // v3-pure fallback: payload travels exactly once, in the script tag.
    private static final String DEFAULT_TEMPLATE = "<!DOCTYPE html>\n<html>\n<head>\n    <meta charset=\"utf-8\">\n    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n    <title>__INERTIA_PAGE_TITLE__</title>\n    @vite('resources/js/app.ts')\n    __INERTIA_SSR_HEAD__\n</head>\n<body>\n    <div id=\"app\">__INERTIA_SSR_BODY__</div>\n    <script type=\"application/json\" data-page=\"app\" __INERTIA_CSP_NONCE__>__INERTIA_PAGE_JSON__</script>\n</body>\n</html>";

    private static final String DEFAULT_TEMPLATE_PATH = "templates/index.html";

    private final Template defaultRootTemplate;
    private final QuteSerializer serializer;
    private final Instance<Engine> quteEngine;
    private final InertiaConfig config;
    private final SsrHandler ssrHandler;
    private final Instance<NonceProvider> nonceProviders;

    private volatile String cachedTemplate;

    @Inject
    public HtmlRenderer(
            @Location("index.html") Template defaultRootTemplate,
            QuteSerializer serializer,
            Instance<Engine> quteEngine,
            InertiaConfig config,
            SsrHandler ssrHandler,
            Instance<NonceProvider> nonceProviders) {
        this.defaultRootTemplate = defaultRootTemplate;
        this.serializer = serializer;
        this.quteEngine = quteEngine;
        this.config = config;
        this.ssrHandler = ssrHandler;
        this.nonceProviders = nonceProviders;
    }

    /**
     * The CSP nonce for the current render, or {@code null} when no
     * {@link NonceProvider} is registered or none applies. Absence keeps the
     * output byte-identical to a build without CSP support.
     */
    String currentNonce() {
        if (nonceProviders == null || nonceProviders.isUnsatisfied()) {
            return null;
        }
        for (var provider : nonceProviders) {
            var nonce = provider.nonce();
            if (nonce != null && !nonce.isBlank()) {
                return nonce.trim();
            }
        }
        return null;
    }

    static String nonceAttribute(String nonce) {
        if (nonce == null || nonce.isBlank()) {
            return "";
        }
        return "nonce=\"" + nonce.replace("\"", "&quot;") + "\"";
    }

    public Uni<String> render(PageObject page) {
        return serializer.serialize(page)
            .chain(json -> {
                if (ssrHandler.isSsrEnabled()) {
                    return renderWithSsr(page, json);
                }
                return Uni.createFrom().item(renderTemplate(page, json, null, null));
            });
    }
    public String renderSync(PageObject page, String json) {
        String ssrBody = null;
        String ssrHead = null;
        if (ssrHandler.isSsrEnabled()) {
            var ttlMillis = ssrCacheTtlMillis();
            var cached = cachedSsrHtml(page, json, ttlMillis);
            if (cached != null) {
                return cached;
            }
            try {
                var timeout = config.ssrReadTimeout() != null ? config.ssrReadTimeout() :
java.time.Duration.ofSeconds(10);
                var ssr = ssrHandler.render(new io.vertx.core.json.JsonObject(json))
                    .await().atMost(timeout);
                ssrBody = ssr.getString("body");
                var headList = ssrHeadList(ssr);
                ssrHead = ssrHead(ssr);
                storeSsrCache(json, ssrBody, headList, ttlMillis);
              } catch (Exception e) {
                LOG.warnf(e, "SSR render failed (sync), falling back to client-side rendering");
                metrics.recordSsrFallback();
              }
        }
        return renderTemplate(page, json, ssrBody, ssrHead);
    }

    @Inject
    io.github.diovamny.quarkus.inertia.metrics.InertiaMetrics metrics
        = io.github.diovamny.quarkus.inertia.metrics.InertiaMetrics.noop();

    @Inject
    SsrCachePolicy ssrCachePolicy;

    private final io.github.diovamny.inertia.core.ssr.SsrResponseCache ssrCache =
        new io.github.diovamny.inertia.core.ssr.SsrResponseCache(200);

    /**
     * Effective SSR cache TTL in millis: per-render override first, then the
     * global setting when caching is enabled, otherwise {@code null} (off).
     */
    Long ssrCacheTtlMillis() {
        if (ssrCachePolicy != null && ssrCachePolicy.ttlMillis() != null) {
            return ssrCachePolicy.ttlMillis();
        }
        if (config.ssrCacheEnabled()) {
            var ttl = config.ssrCacheTtl();
            return ttl != null ? ttl.toMillis() : null;
        }
        return null;
    }

    private String cachedSsrHtml(PageObject page, String json, Long ttlMillis) {
        if (ttlMillis == null || isCacheExcluded(ssrIdentityContext())) {
            return null;
        }
        return ssrCache.get(json, ssrIdentityContext())
            .map(entry -> renderTemplate(page, json, entry.body(), joinHead(entry.head())))
            .orElse(null);
    }

    /**
     * A03.3: whether this render's SSR response must not be cached because it
     * cannot be isolated (the app declared {@code NO_CACHE}).
     */
    private static boolean isCacheExcluded(String identity) {
        return SsrCachePolicy.NO_CACHE.equals(identity);
    }

    /**
     * Identity dimension for the SSR cache key: the hashed session id and the
     * accepted language of the current request. Never {@code null}.
     */
    private String ssrIdentityContext() {
        return ssrCachePolicy != null ? ssrCachePolicy.identityContext() : "";
    }

    private static String joinHead(java.util.List<String> fragments) {
        if (fragments == null || fragments.isEmpty()) {
            return null;
        }
        var sb = new StringBuilder();
        fragments.forEach(fragment -> sb.append(fragment).append("\n"));
        return sb.toString();
    }

    private void storeSsrCache(String json, String body, java.util.List<String> head,
            Long ttlMillis) {
        var identity = ssrIdentityContext();
        if (ttlMillis != null && body != null && !isCacheExcluded(identity)) {
            ssrCache.put(json, body, head, identity, ttlMillis,
                java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    private Uni<String> renderWithSsr(PageObject page, String json) {
        var ttlMillis = ssrCacheTtlMillis();
        var cached = cachedSsrHtml(page, json, ttlMillis);
        if (cached != null) {
            return Uni.createFrom().item(cached);
        }
        return ssrHandler.render(new io.vertx.core.json.JsonObject(json))
            .map(ssr -> {
                var body = ssr.getString("body");
                var head = ssrHeadList(ssr);
                storeSsrCache(json, body, head, ttlMillis);
                return renderTemplate(page, json, body, ssrHead(ssr));
            })
            .onFailure()
            .recoverWithItem(failure -> {
                LOG.warnf(failure, "SSR render failed (async), falling back to client-side rendering");
                metrics.recordSsrFallback();
                return renderTemplate(page, json, null, null);
            });
    }

    private String renderTemplate(PageObject page, String json, String ssrBody, String ssrHead) {
        io.github.diovamny.inertia.core.security.PageSizeGuard.check(json,
            config.maxPageBytes(), config.pageSizeWarningBytes(), page.component(), metrics);
        if (useQute()) {
            return renderWithQute(page, json, ssrBody, ssrHead);
        }
        return renderWithPlaceholders(page, json, ssrBody, ssrHead);
    }

    private String renderWithQute(PageObject page, String json, String ssrBody, String ssrHead) {
        var template = resolveRootTemplate();
        var meta = page.meta() == null ? Map.of() : page.meta();
        var viewData = getViewData();
        var quteData = template
            .data("page", page)
            .data("pageMeta", meta)
            .data("pageTitle", meta.get("title"))
            .data("dataPage", new RawString(SafeJsonEncoder.encodeForScript(json)))
            .data("dataPageAttr", new RawString(escapeHtmlAttribute(json)))
            .data("cspNonce", currentNonce() != null ? currentNonce() : "")
            .data("ssrBody", ssrBody != null ? new RawString(ssrBody) : null)
            .data("ssrHead", ssrHead != null ? new RawString(ssrHead) : null);
        if (viewData != null) {
            for (var entry : viewData.entrySet()) {
                quteData = quteData.data(entry.getKey(), entry.getValue());
            }
            quteData = quteData.data("viewData", viewData);
        }
        return quteData.render();
    }

    private String renderWithPlaceholders(PageObject page, String json, String ssrBody, String ssrHead) {
        String template = getTemplateForCurrentRequest();
        io.github.diovamny.inertia.core.compat.LegacyBootstrapDetector.assertNotLegacyTemplate(template);
        // v3-pure: the page object travels exactly once, in the script tag.
        // The legacy __INERTIA_PAGE__ placeholder (v1/v2 data-page attribute)
        // is blanked, exactly like the Spring adapter does.
        String jsonRaw = SafeJsonEncoder.encodeForScript(json);
        String pageTitle = "Inertia App";
        var meta = page.meta();
        if (meta != null && meta.containsKey("title")) {
            pageTitle = String.valueOf(meta.get("title"));
        }
        pageTitle = escapeHtml(pageTitle);
        String ssrHeadSafe = ssrHead != null ? ssrHead : "";
        String rendered;
        if (template.contains("__INERTIA_ROOT__")) {
            // Protocol-exact root region (same contract as the Spring
            // adapter): on SSR success the sidecar body takes the place of
            // the script tag and root div (single data-page script, single
            // #app with data-server-rendered); otherwise the classic CSR
            // shell, byte-identical to the legacy template output.
            String rootHtml;
            if (ssrBody != null) {
                rootHtml = ssrBody;
            } else {
                rootHtml = "<div id=\"app\"></div>\n    <script type=\"application/json\" data-page=\"app\">"
                    + jsonRaw + "</script>";
            }
            rendered = template
                .replace("__INERTIA_ROOT__", rootHtml)
                .replace("__INERTIA_PAGE__", "")
                .replace("__INERTIA_SSR_HEAD__", ssrHeadSafe)
                .replace("__INERTIA_PAGE_TITLE__", pageTitle)
                .replace("__INERTIA_CSP_NONCE__", nonceAttribute(currentNonce()));
        } else {
            String ssrBodySafe = ssrBody != null ? ssrBody : "";
            rendered = template
               .replace("__INERTIA_PAGE_JSON__", jsonRaw)
               .replace("__INERTIA_PAGE__", "")
                .replace("__INERTIA_SSR_HEAD__", ssrHeadSafe)
                .replace("__INERTIA_SSR_BODY__", ssrBodySafe)
               .replace("__INERTIA_PAGE_TITLE__", pageTitle)
               .replace("__INERTIA_CSP_NONCE__", nonceAttribute(currentNonce()));
        }

        var viewData = getViewData();
        if (viewData != null && !viewData.isEmpty()) {
            for (var entry : viewData.entrySet()) {
                var placeholder = "__VIEW_" + entry.getKey().toUpperCase() + "__";
                var val = entry.getValue() != null ? escapeHtmlAttribute(String.valueOf(entry.getValue())) : "";
                rendered = rendered.replace(placeholder, val);
            }
        }
        return rendered;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getViewData() {
        var ctx = io.vertx.core.Vertx.currentContext();
        if (ctx != null) {
            var val = io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
                ctx, "inertia-view-data");
            if (val instanceof Map<?, ?> map) {
                return (Map<String, Object>) map;
            }
        }
        return null;
    }

    private String getTemplateForCurrentRequest() {
        var override = rootViewOverride();
        if (override != null && !override.isBlank()) {
            String template = loadTemplate(override);
            if (template != null) return template;
            template = loadTemplate(override + ".html");
            if (template != null) return template;
        }
        var rootView = config.rootView();
        if (rootView.isPresent() && !rootView.get().isBlank()) {
            String template = loadTemplate(rootView.get());
            if (template != null) return template;
            template = loadTemplate(rootView.get() + ".html");
            if (template != null) return template;
        }
        var configured = config.rootTemplate();
        if (configured == null || configured.isBlank() || "index.html".equals(configured)) {
            return getCachedTemplate();
        }
        String template = loadTemplate(configured);
        return template != null ? template : getCachedTemplate();
    }

    private String loadTemplate(String name) {
        // Try multiple locations: templates/, META-INF/resources/, and root
        String[] paths = {
            "templates/" + name,
            "META-INF/resources/" + name,
            name
        };
        for (String path : paths) {
            try (InputStream is = getClass().getClassLoader().getResourceAsStream(path)) {
                if (is != null) {
                    return new String(is.readAllBytes(), StandardCharsets.UTF_8);
                }
            } catch (IOException e) {
            }
        }
        return null;
    }

    private String getCachedTemplate() {
        if (cachedTemplate != null) {
            return cachedTemplate;
        }
        synchronized (this) {
            if (cachedTemplate != null) {
                return cachedTemplate;
            }
            try (InputStream is = getClass().getClassLoader().getResourceAsStream(DEFAULT_TEMPLATE_PATH)) {
                if (is != null) {
                    cachedTemplate = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                    return cachedTemplate;
                }
            } catch (IOException e) {
            }
            cachedTemplate = DEFAULT_TEMPLATE.replace("__INERTIA_PAGE_TITLE__", "Inertia App");
            return cachedTemplate;
        }
    }

    private boolean useQute() {
        return config.useQute() && quteEngine.isResolvable();
    }

    private String ssrHead(io.vertx.core.json.JsonObject ssr) {
        var fragments = ssrHeadList(ssr);
        if (fragments == null || fragments.isEmpty()) return null;
        var sb = new StringBuilder();
        fragments.forEach(fragment -> sb.append(fragment).append("\n"));
        return sb.toString();
    }

    private java.util.List<String> ssrHeadList(io.vertx.core.json.JsonObject ssr) {
        var raw = ssr.getValue("head");
        if (raw == null) return null;
        var fragments = new java.util.ArrayList<String>();
        java.util.function.Consumer<Object> add = item -> {
            if (item instanceof String s) {
                fragments.add(s);
            } else if (item instanceof io.vertx.core.json.JsonArray node) {
                fragments.add(renderHeadNode(node));
            }
        };
        if (raw instanceof io.vertx.core.json.JsonArray arr) {
            arr.forEach(add);
        } else if (raw instanceof java.util.List<?> list) {
            list.forEach(add);
        } else if (raw instanceof String s) {
            fragments.add(s);
        }
        return fragments;
    }

    @SuppressWarnings("unchecked")
    private String renderHeadNode(io.vertx.core.json.JsonArray arr) {
        if (arr.isEmpty() || !(arr.getValue(0) instanceof String tag)) return "";
        var sb = new StringBuilder("<").append(tag);
        if (arr.size() > 1 && arr.getValue(1) instanceof Map<?, ?> attrs) {
            for (var entry : ((Map<String, Object>) attrs).entrySet()) {
                var value = entry.getValue();
                if (value != null) {
                    sb.append(' ').append(entry.getKey()).append("=").append("\"").append(value).append("\"");
                }
            }
        }
        if (arr.size() > 2 && arr.getValue(2) != null) {
            sb.append(">").append(arr.getValue(2)).append("</").append(tag).append(">");
        } else {
            sb.append(">");
        }
        return sb.toString();
    }

    private Template resolveRootTemplate() {
        var override = rootViewOverride();
        if (override != null && !override.isBlank()) {
            var template = quteEngine.get().getTemplate(override);
            if (template == null) {
                template = quteEngine.get().getTemplate(override + ".html");
            }
            if (template != null) return template;
        }
        var rootView = config.rootView();
        if (rootView.isPresent() && !rootView.get().isBlank()) {
            var template = quteEngine.get().getTemplate(rootView.get());
            if (template == null) {
                template = quteEngine.get().getTemplate(rootView.get() + ".html");
            }
            if (template != null) return template;
        }
        var configured = config.rootTemplate();
        if (configured == null || configured.isBlank() || "index.html".equals(configured)) {
            return defaultRootTemplate;
        }
        var resolved = quteEngine.get().getTemplate(configured);
        return resolved != null ? resolved : defaultRootTemplate;
    }

    private String rootViewOverride() {
        var ctx = io.vertx.core.Vertx.currentContext();
        if (ctx != null) {
            var override = (String) io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
                ctx, "inertia-root-view");
            if (override != null) return override;
        }
        return null;
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') sb.append("\u0026amp;");
            else if (c == '<') sb.append("\u0026lt;");
            else if (c == '>') sb.append("\u0026gt;");
            else if (c == '"') sb.append("\u0026quot;");
            else if (c == '\'') sb.append("'");
            else sb.append(c);
        }
        return sb.toString();
    }

    private static String escapeHtmlAttribute(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') sb.append("\u0026amp;");
            else if (c == '"') sb.append("\u0026quot;");
            else if (c == '\'') sb.append("'");
            else if (c == '<') sb.append("\u0026lt;");
            else if (c == '>') sb.append("\u0026gt;");
            else sb.append(c);
        }
        return sb.toString();
    }
}
