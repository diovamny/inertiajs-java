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
        var wrapper = new ContentCachingResponseWrapper(response);
        filterChain.doFilter(request, wrapper);

        applyVaryHeader(wrapper);
        applyCustomHeaders(wrapper);
        // P1-4 filter order: process empty-200 conversion first, then redirect
        // normalization (302 -> 303), external, See Other, fragment. Never run
        // transformations twice on the same response.
        applyEmptyResponseRedirect(request, wrapper);
        applyRedirectNormalization(request, wrapper);
        applyPrecognition(wrapper);
        applyEtag(request, wrapper);
        wrapper.copyBodyToResponse();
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
        if (location == null) {
            return;
        }
        var decision = io.github.diovamny.inertia.core.protocol.RedirectClassifier.classify(
            request.getMethod(), response.getStatus(), InertiaRequestContext.isInertiaRequest(),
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
                io.github.diovamny.spring.inertia.util.VaryHeaderUtil.addTo(response, "X-Inertia");
            }
            case CONFLICT_REDIRECT -> {
                response.setStatus(409);
                response.setHeader("X-Inertia-Redirect", decision.location());
                response.setHeader("Location", null);
                io.github.diovamny.spring.inertia.util.VaryHeaderUtil.addTo(response, "X-Inertia");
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

    /**
     * Convert successful precognition responses into the 204 the
     * laravel-precognition client expects. The 422 failure responses built
     * by the {@code PrecognitionHandler} already carry the
     * {@code Precognition: true} header and are left untouched.
     */
    private void applyPrecognition(ContentCachingResponseWrapper response) {
        if (InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_PRECOGNITION) == null) {
            return;
        }
        if (response.getStatus() >= 400) {
            return;
        }
        response.setStatus(204);
        response.setHeader("Precognition", "true");
        response.setHeader("Precognition-Success", "true");
        io.github.diovamny.spring.inertia.util.VaryHeaderUtil.addTo(response, "Precognition");
        response.resetBuffer();
    }

    private void applyEmptyResponseRedirect(HttpServletRequest request, ContentCachingResponseWrapper response) {
        if (response.getStatus() == 200 && response.getContentAsByteArray().length == 0
                && !"GET".equalsIgnoreCase(request.getMethod())) {
            var target = io.github.diovamny.inertia.core.protocol.SafeReferer.emptyResponseRedirectTarget(
                request.getMethod(),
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
            flashStore.putAll(restored);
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
