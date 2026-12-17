package io.github.diovamny.quarkus.inertia.vertx;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import io.vertx.core.Context;
import io.vertx.core.MultiMap;
import io.vertx.core.Vertx;
import io.vertx.ext.web.RoutingContext;

import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.security.InertiaCsrfService;

/**
 * Reactive counterpart of the JAX-RS {@code InertiaResponseFilter}: decorates
 * the response built by the processors before it is written to the Vert.x
 * response — custom headers, the {@code Vary: X-Inertia} header, redirect
 * rewriting (409 conflicts for {@code #} and external URLs, 302→303 for
 * PUT/PATCH/DELETE), the lazy ETag/304 optimization and the CSRF cookie.
 */
@ApplicationScoped
public class InertiaResponseDecorator {

    @Inject
    InertiaConfig config;

    @Inject
    InertiaCsrfService csrfService;

    @Inject
    io.github.diovamny.inertia.core.spi.FlashStore flashStore;

    /**
     * Decorate the given response for the reactive routes transport.
     *
     * @param rc       the routing context
     * @param response the response built by the processors
     * @return the decorated status/headers/entity triple
     */
    public DecoratedResponse decorate(RoutingContext rc, Response response) {
        var headers = MultiMap.caseInsensitiveMultiMap();
        response.getHeaders().forEach((k, vs) -> vs.forEach(v -> headers.add(k, String.valueOf(v))));
        int status = response.getStatus();
        Object entity = safeEntity(response);

        var ctx = io.vertx.core.Vertx.currentContext();
        if (ctx != null) {
            applyCustomHeaders(headers, ctx);
            applyCsrfCookie(headers, ctx);
        }

        var isPrecognition = ctx != null
            && io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.isTrue(ctx, "inertia-precognition");
        if (isPrecognition) {
            if (status >= 400) {
                return new DecoratedResponse(status, headers, entity);
            }
            headers.set("Precognition", "true");
            headers.set("Precognition-Success", "true");
            io.github.diovamny.quarkus.inertia.util.VaryHeaderUtil.addTo(headers, "Precognition");
            return new DecoratedResponse(Response.Status.NO_CONTENT.getStatusCode(), headers, null);
        }

        var isInertia = ctx != null
            && io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.isTrue(ctx, "inertia-request");
        if (!isInertia) {
            return new DecoratedResponse(status, headers, entity);
        }

        io.github.diovamny.quarkus.inertia.util.VaryHeaderUtil.addTo(headers, "X-Inertia");

        if (status == 200) {
            if (isEmpty(entity)) {
                // P1-4 filter order: empty-200 conversion first, then redirect
                // normalization, external, See Other, fragment. Never twice.
                return handleEmptyResponse(rc, ctx, headers);
            }
            return handleConditionalRequest(rc, ctx, headers, entity);
        }

        if (isRedirect(status)) {
            return handleRedirect(rc, ctx, status, headers, entity);
        }

        return new DecoratedResponse(status, headers, entity);
    }

    private void applyCustomHeaders(MultiMap headers, Context ctx) {
        @SuppressWarnings("unchecked")
        var custom = (Map<String, Object>) io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
            ctx, "inertia-response-headers");
        if (custom == null || custom.isEmpty()) return;
        for (var entry : custom.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) continue;
            headers.set(entry.getKey(), String.valueOf(entry.getValue()));
        }
    }

    private void applyCsrfCookie(MultiMap headers, Context ctx) {
        // Prefer routing-context value (G-17 isolation); fall back to event-loop context.
        Object handled = null;
        Object tokenObj = null;
        var rc = io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.routingContext(ctx);
        if (rc != null) {
            handled = rc.get(InertiaCsrfService.CONTEXT_HANDLED);
            tokenObj = rc.get(InertiaCsrfService.CONTEXT_TOKEN);
        }
        if (handled == null) {
            handled = io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
                ctx, InertiaCsrfService.CONTEXT_HANDLED);
        }
        if (tokenObj == null) {
            tokenObj = io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
                ctx, InertiaCsrfService.CONTEXT_TOKEN);
        }
        if (!Boolean.TRUE.equals(handled)) return;
        var token = (String) tokenObj;
        if (token != null && shouldEmitCsrfCookie(rc, token)) {
            headers.add("Set-Cookie", csrfService.cookieHeader(token));
        }
    }

    private boolean shouldEmitCsrfCookie(
            io.vertx.ext.web.RoutingContext rc, String sessionToken) {
        if (!csrfService.isLazyRefresh() || rc == null) {
            return true;
        }
        var requestCookie = rc.request().getCookie("XSRF-TOKEN");
        var presented = requestCookie != null ? requestCookie.getValue() : null;
        return InertiaCsrfService.shouldEmitCookie(true,
            rc.request().method().name(), presented, sessionToken);
    }

    private DecoratedResponse handleRedirect(RoutingContext rc, Context ctx, int status,
            MultiMap headers, Object entity) {
        if (headers.get("X-Inertia-Location") != null) {
            return new DecoratedResponse(status, headers, entity);
        }

        String location = headers.get("Location");
        if (location == null) {
            return new DecoratedResponse(status, headers, entity);
        }

        var isPrefetch = io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.isTrue(
            ctx, "inertia-prefetch");
        var method = (String) io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
            ctx, "request-method");

        String scheme = null;
        String authority = null;
        try {
            var request = rc != null ? rc.request() : null;
            if (request != null) {
                scheme = request.scheme();
                authority = request.authority() != null ? request.authority().toString() : null;
            }
        } catch (Exception ignored) {
            // No origin information: absolute targets fail closed to external.
        }

        var decision = io.github.diovamny.inertia.core.protocol.RedirectClassifier.classify(
            method, status, true, isPrefetch, false, location, scheme, authority);

        return switch (decision.kind()) {
            case REJECTED -> {
                headers.remove("Location");
                yield new DecoratedResponse(Response.Status.BAD_REQUEST.getStatusCode(), headers, null);
            }
            case CONFLICT_LOCATION -> {
                headers.remove("Location");
                headers.set("X-Inertia-Location", decision.location());
                yield new DecoratedResponse(Response.Status.CONFLICT.getStatusCode(), headers, null);
            }
            case CONFLICT_REDIRECT -> {
                headers.remove("Location");
                headers.set("X-Inertia-Redirect", decision.location());
                yield new DecoratedResponse(Response.Status.CONFLICT.getStatusCode(), headers, null);
            }
            case LOCATION -> {
                if (decision.location() != null && !decision.location().equals(location)) {
                    headers.set("Location", decision.location());
                }
                yield new DecoratedResponse(decision.status(), headers, entity);
            }
        };
    }

    private DecoratedResponse handleEmptyResponse(RoutingContext rc, Context ctx, MultiMap headers) {
        String referer = (String) io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
            ctx, "referer-url");
        String method = requestMethod(rc);
        java.net.URI requestUri = null;
        try {
            var request = rc != null ? rc.request() : null;
            if (request != null && request.absoluteURI() != null) {
                requestUri = java.net.URI.create(request.absoluteURI());
            }
        } catch (Exception ignored) {
            // no origin info; SafeReferer rejects; fallback uses contextPath if known
        }
        String contextPath = contextPath(rc);
        String target = io.github.diovamny.inertia.core.protocol.SafeReferer.emptyResponseRedirectTarget(
            method, referer, requestUri, contextPath);
        if (target == null) {
            return new DecoratedResponse(Response.Status.OK.getStatusCode(), headers, null);
        }
        // Drain-and-restore: flash prepared for this page must not be lost.
        restoreFlash();
        headers.set("Location", target);
        return handleRedirect(rc, ctx, Response.Status.FOUND.getStatusCode(), headers, null);
    }

    private static String requestMethod(RoutingContext rc) {
        try {
            var method = rc != null && rc.request() != null && rc.request().method() != null
                ? rc.request().method().name() : null;
            return method == null ? "" : method;
        } catch (Exception e) {
            return "";
        }
    }

    private static String contextPath(RoutingContext rc) {
        try {
            if (rc == null) return null;
            String mountPoint = rc.mountPoint();
            if (mountPoint == null || mountPoint.isEmpty() || mountPoint.equals("/")) return "";
            if (mountPoint.endsWith("/")) return mountPoint.substring(0, mountPoint.length() - 1);
            return mountPoint;
        } catch (Exception e) {
            return null;
        }
    }

    private DecoratedResponse handleConditionalRequest(RoutingContext rc, Context ctx,
            MultiMap headers, Object entity) {
        if (!config.lazyEtagEnabled()) {
            return new DecoratedResponse(Response.Status.OK.getStatusCode(), headers, entity);
        }

        String etag;
        try {
            etag = computeEtag(entity, ctx);
        } catch (Exception e) {
            return new DecoratedResponse(Response.Status.OK.getStatusCode(), headers, entity);
        }
        if (etag == null) {
            return new DecoratedResponse(Response.Status.OK.getStatusCode(), headers, entity);
        }

        headers.set("ETag", etag);

        var method = requestMethod(rc);
        var ifNoneMatch = rc.request().getHeader("If-None-Match");
        if (ifNoneMatch != null
                && io.github.diovamny.inertia.core.protocol.IfNoneMatch.matchesIfNoneMatch(ifNoneMatch, etag)) {
            boolean bodyless = method.equalsIgnoreCase("GET") || method.equalsIgnoreCase("HEAD");
            if (bodyless) {
                restoreFlash();
                return new DecoratedResponse(Response.Status.NOT_MODIFIED.getStatusCode(), headers, null);
            }
            // RFC: match on unsafe methods => 412, never 304. Framework
            // `If-Match`/`If-Unmodified-Since` results already processed
            // upstream are left untouched; we only run on 200.
            return new DecoratedResponse(412, headers, null);
        }

        return new DecoratedResponse(Response.Status.OK.getStatusCode(), headers, entity);
    }

    private void restoreFlash() {
        var ctx = Vertx.currentContext();
        if (ctx == null) return;
        var snapshot = io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
            ctx, "inertia-flash-snapshot");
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

    private String computeEtag(Object entity, Context ctx) {
        if (entity == null || entity instanceof String s && s.isBlank()) return null;

        var clientVersion = io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
            ctx, "inertia-version");
        var partialComponent = io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
            ctx, "inertia-partial-component");
        var partialData = io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
            ctx, "inertia-partial-data");
        var partialExcept = io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals.get(
            ctx, "inertia-partial-except");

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

    private boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private Object safeEntity(Response response) {
        try {
            return response.getEntity();
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isEmpty(Object entity) {
        if (entity == null) return true;
        if (entity instanceof String s && s.isBlank()) return true;
        return false;
    }
}
