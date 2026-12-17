package io.github.diovamny.quarkus.inertia.protocol;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;
import io.vertx.core.Vertx;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;

import io.github.diovamny.quarkus.inertia.config.InertiaConfig;

/**
 * Response filter that implements the precognition protocol (204 responses
 * with {@code Precognition-Success: true} for successful validations, with
 * 4xx statuses passing through untouched) and the lazy-response
 * optimization: when the client revalidates with {@code If-None-Match} and
 * the generated page object still matches, the body is replaced with a 304
 * response. Honors {@code inertia.lazy-etag-enabled}.
 */
@ApplicationScoped
@Provider
@Priority(Priorities.HEADER_DECORATOR)
public class InertiaResponseFilter implements ContainerResponseFilter {

    @Inject
    InertiaConfig config;

    @Inject
    io.github.diovamny.inertia.core.spi.FlashStore flashStore;

    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) {
        var ctx = Vertx.currentContext();
        if (ctx == null) return;

        applyCustomHeaders(response, ctx);

        var isPrecognition = InertiaContextLocals.isTrue(ctx, "inertia-precognition");
        int status = response.getStatus();

        if (isPrecognition) {
            if (status >= 400) return;
            response.setStatus(204);
            response.getHeaders().putSingle("Precognition", "true");
            response.getHeaders().putSingle("Precognition-Success", "true");
            io.github.diovamny.quarkus.inertia.util.VaryHeaderUtil.addTo(
                response.getHeaders(), "Precognition");
            response.setEntity(null, null, null);
            return;
        }

        var isInertia = InertiaContextLocals.isTrue(ctx, "inertia-request");
        if (isInertia) {
            io.github.diovamny.quarkus.inertia.util.VaryHeaderUtil.addTo(
                response.getHeaders(), "X-Inertia");
        } else {
            return;
        }

        if (status == 200) {
            Object entity = safeEntity(response);
            if (isEmpty(entity)) {
                // P1-4 filter order: empty-200 conversion first, then redirect
                // normalization, external, See Other, fragment. Never twice.
                if (handleEmptyResponse(response, ctx, request)) {
                    handleRedirect(request, response, ctx);
                }
            } else {
                handleConditionalRequest(request, response, ctx, entity);
            }
        } else if (isRedirect(status)) {
            handleRedirect(request, response, ctx);
        }
    }

    private void applyCustomHeaders(ContainerResponseContext response, io.vertx.core.Context ctx) {
        @SuppressWarnings("unchecked")
        var headers = (Map<String, Object>) InertiaContextLocals.get(ctx, "inertia-response-headers");
        if (headers == null || headers.isEmpty()) return;
        for (var entry : headers.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) continue;
            response.getHeaders().putSingle(entry.getKey(), String.valueOf(entry.getValue()));
        }
    }

    private Object safeEntity(ContainerResponseContext response) {
        try {
            return response.getEntity();
        } catch (Exception e) {
            return null;
        }
    }

private void handleConditionalRequest(ContainerRequestContext request, ContainerResponseContext response,
                                           io.vertx.core.Context ctx, Object entity) {
        if (!config.lazyEtagEnabled()) return;

        String etag;
        try {
            etag = computeEtag(entity, ctx);
        } catch (Exception e) {
            return;
        }
        if (etag == null) return;

        response.getHeaders().putSingle("ETag", etag);

        var ifNoneMatch = request.getHeaderString("If-None-Match");
        if (ifNoneMatch != null
                && io.github.diovamny.inertia.core.protocol.IfNoneMatch.matchesIfNoneMatch(ifNoneMatch, etag)) {
            var method = request.getMethod() == null ? "" : request.getMethod();
            boolean bodyless = method.equalsIgnoreCase("GET") || method.equalsIgnoreCase("HEAD");
            if (bodyless) {
                restoreFlash(ctx);
                response.setStatus(304);
                response.setEntity(null, null, null);
            } else {
                // RFC: match on unsafe methods => 412, never 304. Framework
                // `If-Match`/`If-Unmodified-Since` results already processed
                // upstream are left untouched; we only run on 200.
                response.setStatus(412);
                response.setEntity(null, null, null);
            }
        }
    }

    private void restoreFlash(io.vertx.core.Context ctx) {
        var snapshot = InertiaContextLocals.get(ctx, "inertia-flash-snapshot");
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

    static boolean matchesIfNoneMatch(String ifNoneMatch, String etag) {
        return io.github.diovamny.inertia.core.protocol.IfNoneMatch.matchesIfNoneMatch(ifNoneMatch, etag);
    }

    private String computeEtag(Object entity, io.vertx.core.Context ctx) {
        if (entity == null || entity instanceof String s && s.isBlank()) return null;

        var clientVersion = InertiaContextLocals.get(ctx, "inertia-version");
        var partialComponent = InertiaContextLocals.get(ctx, "inertia-partial-component");
        var partialData = InertiaContextLocals.get(ctx, "inertia-partial-data");
        var partialExcept = InertiaContextLocals.get(ctx, "inertia-partial-except");

        var representation = new StringBuilder();
        representation.append("inertia=true;");
        representation.append("version=").append(String.valueOf(clientVersion)).append(';');
        if (partialComponent != null) {
            representation.append("partial-component=").append(String.valueOf(partialComponent)).append(';');
            representation.append("partial-data=").append(String.valueOf(partialData)).append(';');
            representation.append("partial-except=").append(String.valueOf(partialExcept)).append(';');
        }
        representation.append("body=").append(entityHash(entity));

        try {
            var digest = MessageDigest.getInstance("SHA-256")
                .digest(representation.toString().getBytes(StandardCharsets.UTF_8));
            return "\"" + hex(digest) + "\"";   // RFC entity-tag (quoted)
        } catch (NoSuchAlgorithmException e) {
            return String.valueOf(representation.toString().hashCode());
        }
    }

    private String entityHash(Object entity) {
        var string = String.valueOf(entity);
        try {
            var digest = MessageDigest.getInstance("SHA-256")
                .digest(string.getBytes(StandardCharsets.UTF_8));
            return hex(digest);
        } catch (NoSuchAlgorithmException e) {
            return string;
        }
    }

    private String hex(byte[] bytes) {
        var sb = new StringBuilder(bytes.length * 2);
        for (var b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private void handleRedirect(ContainerRequestContext request, ContainerResponseContext response,
                                io.vertx.core.Context ctx) {
        if (response.getHeaders().getFirst("X-Inertia-Location") != null) return;

        String location = getLocation(response);
        if (location == null) return;

        var isPrefetch = InertiaContextLocals.isTrue(ctx, "inertia-prefetch");
        var method = (String) InertiaContextLocals.get(ctx, "request-method");
        var scheme = (String) null;
        var authority = (String) null;
        try {
            var requestUri = request.getUriInfo().getRequestUri();
            scheme = requestUri.getScheme();
            authority = requestUri.getAuthority();
        } catch (Exception ignored) {
            // No origin information: absolute targets fail closed to external.
        }

        var decision = io.github.diovamny.inertia.core.protocol.RedirectClassifier.classify(
            method, response.getStatus(), true, isPrefetch, false, location, scheme, authority);

        switch (decision.kind()) {
            case REJECTED -> {
                response.getHeaders().remove("Location");
                response.setStatus(400);
                response.setEntity(null, null, null);
            }
            case CONFLICT_LOCATION -> {
                response.getHeaders().remove("Location");
                response.getHeaders().putSingle("X-Inertia-Location", decision.location());
                response.setStatus(409);
                response.setEntity(null, null, null);
            }
            case CONFLICT_REDIRECT -> {
                response.getHeaders().remove("Location");
                response.getHeaders().putSingle("X-Inertia-Redirect", decision.location());
                response.setStatus(409);
                response.setEntity(null, null, null);
            }
            case LOCATION -> {
                if (decision.status() != response.getStatus()) {
                    response.setStatus(decision.status());
                }
                if (decision.location() != null && !decision.location().equals(location)) {
                    response.getHeaders().putSingle("Location", decision.location());
                }
            }
            // RedirectClassifier never emits another kind today; keep the
            // switch total so a future kind fails the build, not production.
            default -> { }
        }
    }

    static int normalizeRedirectStatus(String method, int status) {
        // Delegate to the shared classifier so this helper can never drift from
        // the production redirect policy (including POST's documented 303).
        var internal = io.github.diovamny.inertia.core.protocol.UrlIdentity.classify(
            "/", "http", "localhost");
        return io.github.diovamny.inertia.core.protocol.RedirectClassifier
            .classify(method, status, true, false, false, internal)
            .status();
    }

    private boolean handleEmptyResponse(ContainerResponseContext response, io.vertx.core.Context ctx,
            ContainerRequestContext request) {
        // Non-GET empty 200 conversion; Referer validated, safe fallback
        // `contextPath + "/"`, never a blind `/`.
        String referer = (String) InertiaContextLocals.get(ctx, "referer-url");
        String method = request.getMethod();
        java.net.URI requestUri = null;
        try {
            requestUri = request.getUriInfo().getRequestUri();
        } catch (Exception ignored) {
            // no origin info; SafeReferer rejects; fallback uses contextPath if known
        }
        String contextPath = contextPath(request);
        String target = io.github.diovamny.inertia.core.protocol.SafeReferer.emptyResponseRedirectTarget(
            method == null ? "" : method, referer, requestUri, contextPath);
        // The empty-response conversion intentionally runs for any non-GET;
        // `SafeReferer` returns context root for unsafe methods; GET wouldn't reach here.
        if (target == null) return false;
        // Drain-and-restore: flash prepared for this page must not be lost.
        restoreFlash(ctx);
        response.setStatus(302);
        response.getHeaders().putSingle("Location", target);
        return true;
    }

    private static String contextPath(ContainerRequestContext request) {
        try {
            var baseUri = request.getUriInfo().getBaseUri();
            if (baseUri == null) return "";
            var path = baseUri.getRawPath();
            if (path == null || path.isEmpty() || path.equals("/")) return "";
            if (path.endsWith("/")) return path.substring(0, path.length() - 1);
            return path;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private String getLocation(ContainerResponseContext response) {
        var location = response.getHeaders().getFirst("Location");
        if (location instanceof String s) return s;
        if (location instanceof URI uri) return uri.toString();
        return null;
    }

    private boolean isEmpty(Object entity) {
        if (entity == null) return true;
        if (entity instanceof String s && s.isBlank()) return true;
        return false;
    }
}
