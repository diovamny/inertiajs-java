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

        if (isRedirect(status)) {
            handleRedirect(request, response, ctx);
            return;
        }

        if (status == 200) {
            Object entity = safeEntity(response);
            if (isEmpty(entity)) {
                handleEmptyResponse(response, ctx);
            } else {
                handleConditionalRequest(request, response, ctx, entity);
            }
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

        if ("GET".equalsIgnoreCase(request.getMethod())) {
            var ifNoneMatch = request.getHeaderString("If-None-Match");
            if (ifNoneMatch != null && matchesIfNoneMatch(ifNoneMatch, etag)) {
                restoreFlash(ctx);
                response.setStatus(304);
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
            flashStore.putAll(restored);
        }
    }

    /**
     * Check if the If-None-Match header matches the ETag, supporting
     * wildcard {@code *} and weak validators {@code W/}.
     */
    private static boolean matchesIfNoneMatch(String ifNoneMatch, String etag) {
        for (var candidate : ifNoneMatch.split(",")) {
            var trimmed = candidate.trim();
            if (trimmed.equals("*") || trimmed.equals(etag) || trimmed.equals("W/" + etag)) {
                return true;
            }
        }
        return false;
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
            return hex(digest);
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

        if (location.contains("#") && !isPrefetch) {
            response.setStatus(409);
            response.getHeaders().putSingle("X-Inertia-Redirect", location);
            response.setEntity(null, null, null);
            return;
        }

        var method = (String) InertiaContextLocals.get(ctx, "request-method");
        int currStatus = response.getStatus();

        if (isExternalRedirect(request, location) && !isPrefetch
                && "GET".equalsIgnoreCase(method) && currStatus == 302) {
            response.setStatus(409);
            response.getHeaders().putSingle("X-Inertia-Location", location);
            response.setEntity(null, null, null);
            return;
        }

        if (method != null && isPutPatchDelete(method) && currStatus == 302) {
            response.setStatus(303);
        }
    }

    static int normalizeRedirectStatus(String method, int status) {
        if (method != null && isPutPatchDelete(method) && status == 302) {
            return 303;
        }
        return status;
    }

    private void handleEmptyResponse(ContainerResponseContext response, io.vertx.core.Context ctx) {
        String referer = (String) InertiaContextLocals.get(ctx, "referer-url");
        if (referer != null && !referer.isBlank()) {
            response.setStatus(302);
            response.getHeaders().putSingle("Location", referer);
        }
    }

    private boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    static boolean isPutPatchDelete(String method) {
        return io.github.diovamny.inertia.core.protocol.StateChangingMethods.requiresSeeOther(method);
    }

    private boolean isExternalRedirect(ContainerRequestContext request, String location) {
        if (location.startsWith("/")) return false;
        try {
            var requestUri = request.getUriInfo().getRequestUri();
            var redirectUri = URI.create(location);
            if (!redirectUri.isAbsolute()) return false;
            return !requestUri.getAuthority().equals(redirectUri.getAuthority())
                || !requestUri.getScheme().equals(redirectUri.getScheme());
        } catch (Exception e) {
            return true;
        }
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
