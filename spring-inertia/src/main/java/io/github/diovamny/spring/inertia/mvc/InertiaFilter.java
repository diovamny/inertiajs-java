package io.github.diovamny.spring.inertia.mvc;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.spring.inertia.internal.InertiaRequestContext;
import io.github.diovamny.spring.inertia.protocol.InertiaHeaderExtractor;
import io.github.diovamny.spring.inertia.protocol.PageObjectBuilder;

/**
 * Post-processes every response of the visit:
 *
 * <ul>
 *   <li>adds {@code Vary: X-Inertia}</li>
 *   <li>applies custom headers registered via the request context</li>
 *   <li>computes the lazy ETag and answers 304 on cache hits</li>
 *   <li>redirects empty 200 responses back to the referer</li>
 *   <li>normalizes 302 redirects of state-changing requests to 303</li>
 *   <li>converts external 302 redirects on Inertia GET visits into 409 +
 *       {@code X-Inertia-Location}; same-origin redirects pass through so
 *       the client follows them transparently (required for
 *       preserve-fragment visits)</li>
 *   <li>converts successful precognition responses into 204 +
 *       {@code Precognition-Success}</li>
 * </ul>
 */
public class InertiaFilter extends OncePerRequestFilter {

    private final InertiaProperties properties;
    private final io.github.diovamny.inertia.core.spi.FlashStore flashStore;

    public InertiaFilter(InertiaProperties properties,
            io.github.diovamny.inertia.core.spi.FlashStore flashStore) {
        this.properties = properties;
        this.flashStore = flashStore;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        // H01: the interceptor that populates request attributes runs INSIDE
        // the chain, so before it we can only rely on raw headers. Only
        // Inertia JSON visits and precognition need post-processing; every
        // other response (initial HTML document, downloads, SSE, plain REST)
        // goes straight through and is never buffered in memory.
        if (!isInertiaHeader(request) && !isPrecognitionHeader(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        var wrapper = new ContentCachingResponseWrapper(response);
        filterChain.doFilter(request, wrapper);

        // RequestContextHolder may not be bound (plain servlet chains, unit
        // tests); fall back to the raw headers, same signal used to wrap.
        var inertia = InertiaRequestContext.isInertiaRequest() || isInertiaHeader(request);
        var precognition = InertiaRequestContext.get(
            InertiaHeaderExtractor.CONTEXT_PRECOGNITION) != null || isPrecognitionHeader(request);
        var adapterPage = InertiaRequestContext.get(
            PageObjectBuilder.CONTEXT_LAST_PAGE) != null;

        try {
            // Precognition is independent of the Inertia flag (Quarkus parity).
            if (applyPrecognition(wrapper, precognition)) {
                return;
            }
            if (inertia || adapterPage) {
                applyVaryHeader(wrapper);
                applyCustomHeaders(wrapper);
            }
            if (!inertia) {
                return;   // Quarkus InertiaResponseFilter: early return for non-Inertia.
            }
            // P1-4 order: empty-200 first, then exactly one redirect
            // classification (302 -> 303, external, See Other, fragment).
            applyEmptyResponseRedirect(request, wrapper);
            applyRedirectNormalization(request, wrapper);
            applyEtag(request, wrapper);
        } finally {
            wrapper.copyBodyToResponse();
        }
    }

    private static boolean isInertiaHeader(HttpServletRequest request) {
        return hasTrueHeader(request, "X-Inertia");
    }

    private static boolean isPrecognitionHeader(HttpServletRequest request) {
        return hasHeader(request, "X-Inertia-Precognition") || hasHeader(request, "Precognition");
    }

    private static boolean hasTrueHeader(HttpServletRequest request, String name) {
        var value = request.getHeader(name);
        return value != null && ("true".equalsIgnoreCase(value) || Boolean.parseBoolean(value));
    }

    private static boolean hasHeader(HttpServletRequest request, String name) {
        var value = request.getHeader(name);
        return value != null && !value.isBlank();
    }

    private void applyVaryHeader(ContentCachingResponseWrapper response) {
        io.github.diovamny.spring.inertia.util.VaryHeaderUtil.addTo(response, "X-Inertia");
    }

    @SuppressWarnings("unchecked")
    private void applyCustomHeaders(ContentCachingResponseWrapper response) {
        var stored = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_CUSTOM_HEADERS);
        if (stored instanceof Map<?, ?> map) {
            for (var entry : ((Map<String, String>) map).entrySet()) {
                response.setHeader(entry.getKey(), entry.getValue());
            }
        }
    }

    private void applyRedirectNormalization(HttpServletRequest request, ContentCachingResponseWrapper response) {
        var location = response.getHeader("Location");
        // H01.4/H01.5: only real redirects, and never re-normalize a response
        // already classified by RedirectProcessor (Quarkus has the same guard).
        if (location == null || !isRedirect(response.getStatus())
                || response.getHeader("X-Inertia-Location") != null
                || response.getHeader("X-Inertia-Redirect") != null) {
            return;
        }
        // Inside the Inertia-only gate the classifier must see inertia=true;
        // non-Inertia routes were never wrapped and stay untouched.
        var decision = io.github.diovamny.inertia.core.protocol.RedirectClassifier.classify(
            request.getMethod(), response.getStatus(), true,
            isPrefetch(), false, location, request.getScheme(), authority(request));
        switch (decision.kind()) {
            case REJECTED -> {
                response.setStatus(400);
                response.setHeader("Location", null);
            }
            case CONFLICT_LOCATION -> {
                response.setStatus(409);
                response.setHeader("X-Inertia-Location", decision.location());
                response.setHeader("Location", null);
            }
            case CONFLICT_REDIRECT -> {
                response.setStatus(409);
                response.setHeader("X-Inertia-Redirect", decision.location());
                response.setHeader("Location", null);
            }
            case LOCATION -> {
                if (decision.status() != response.getStatus()) {
                    response.setStatus(decision.status());
                }
                if (decision.location() != null && !decision.location().equals(location)) {
                    response.setHeader("Location", decision.location());
                }
            }
            // RedirectClassifier never emits another kind today; keep the
            // switch total so a future kind fails the build, not production.
            default -> { }
        }
    }

    private static String authority(HttpServletRequest request) {
        var host = request.getServerName();
        if (host == null || host.isBlank()) {
            return null;
        }
        var port = request.getServerPort();
        return host.indexOf(':') >= 0 ? "[" + host + "]:" + port : host + ":" + port;
    }

    private static boolean isPrefetch() {
        return "true".equals(InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_PREFETCH));
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    /**
     * Convert successful precognition responses into the 204 the
     * laravel-precognition client expects. The 422 failure responses built
     * by the {@code PrecognitionHandler} already carry the
     * {@code Precognition: true} header and are left untouched.
     */
    private boolean applyPrecognition(ContentCachingResponseWrapper response, boolean precognition) {
        if (!precognition || response.getStatus() >= 400) {
            return false;
        }
        response.setStatus(204);
        response.setHeader("Precognition", "true");
        response.setHeader("Precognition-Success", "true");
        io.github.diovamny.spring.inertia.util.VaryHeaderUtil.addTo(response, "Precognition");
        response.resetBuffer();
        return true;
    }

    private void applyEmptyResponseRedirect(HttpServletRequest request, ContentCachingResponseWrapper response) {
        var method = request.getMethod();
        // H01.2: HEAD/OPTIONS are bodyless by definition and must not be
        // rewritten into redirects. Only unsafe, non-bodyless methods qualify.
        boolean bodyless = "GET".equalsIgnoreCase(method)
            || "HEAD".equalsIgnoreCase(method)
            || "OPTIONS".equalsIgnoreCase(method);
        if (response.getStatus() == 200 && response.getContentAsByteArray().length == 0 && !bodyless) {
            var target = io.github.diovamny.inertia.core.protocol.SafeReferer.emptyResponseRedirectTarget(
                method,
                request.getHeader("Referer"),
                springRequestUri(request),
                request.getContextPath());
            if (target != null) {
                // Drain-and-restore: the flash prepared for this page must not be
                // lost when the empty 200 turns into a redirect. Put it back so
                // the next real page can consume it.
                restoreFlash();
                response.setStatus(302);
                response.setHeader("Location", target);
            }
        }
    }

    /** Build an absolute current-request URI (scheme/authority/path/query). */
    private static java.net.URI springRequestUri(HttpServletRequest request) {
        try {
            var url = request.getRequestURL().toString();
            var query = request.getQueryString();
            if (query != null && !query.isEmpty()) {
                url = url + "?" + query;
            }
            return java.net.URI.create(url);
        } catch (Exception e) {
            return null;
        }
    }

    private void applyEtag(HttpServletRequest request, ContentCachingResponseWrapper response) {
        if (!properties.isLazyEtagEnabled()) {
            return;
        }
        if (response.getStatus() != 200 || response.getHeader("X-Inertia") == null) {
            return;
        }
        var body = response.getContentAsByteArray();
        var etag = "\"" + sha256(body) + "\"";
        response.setHeader("ETag", etag);
        var ifNoneMatch = request.getHeader("If-None-Match");
        if (ifNoneMatch != null
                && io.github.diovamny.inertia.core.protocol.IfNoneMatch.matchesIfNoneMatch(ifNoneMatch, etag)) {
            var method = request.getMethod();
            boolean bodyless = method != null
                && (method.equalsIgnoreCase("GET") || method.equalsIgnoreCase("HEAD"));
            if (bodyless) {
                // The page was already built (and its flash drained) before the
                // conditional request was evaluated. A 304 has no page, so put the
                // flash back for the next real page.
                restoreFlash();
                response.setStatus(304);
                response.setContentLength(0);
                response.resetBuffer();
            } else {
                // RFC: If-None-Match match on unsafe methods is 412, never 304;
                // framework `If-Match` / `If-Unmodified-Since` results already
                // processed upstream are left untouched (we only run on 200).
                response.setStatus(412);
                response.setContentLength(0);
                response.resetBuffer();
            }
        }
    }

    private void restoreFlash() {
        var snapshot = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_FLASH_SNAPSHOT);
        if (snapshot instanceof Map<?, ?> flashed && !flashed.isEmpty()) {
            Map<String, Object> restored = new java.util.LinkedHashMap<>();
            for (var entry : flashed.entrySet()) {
                if (entry.getKey() instanceof String key) {
                    restored.put(key, entry.getValue());
                }
            }
            // H03: merge without clobbering flash written by a later visit.
            flashStore.restore(restored);
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
