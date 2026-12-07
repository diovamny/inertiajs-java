package io.github.diovamny.quarkus.inertia.protocol;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import io.smallrye.mutiny.Uni;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServerRequest;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;

import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.quarkus.inertia.vertx.ReactiveResponseWriter;

import java.util.Map;

/**
 * Builds the redirect responses for Inertia visits. All status/shape
 * decisions live in inertia-core ({@code UrlIdentity} +
 * {@code RedirectClassifier}); this class only builds the JAX-RS response
 * around that decision:
 *
 * <ul>
 *   <li>plain {@code 302} for GET/HEAD; {@code 303} when the method requires
 *       See Other ({@code PUT}, {@code PATCH}, {@code DELETE}, {@code QUERY})
 *       or is a {@code POST} (historical policy)</li>
 *   <li>validated external HTTP(S) redirects on an Inertia visit become
 *       {@code 409 + X-Inertia-Location} for {@code 301}/{@code 302}/
 *       {@code 303}; {@code 307}/{@code 308} stay intact</li>
 *   <li>same-origin fragment redirects on an Inertia visit become
 *       {@code 409 + X-Inertia-Redirect}</li>
 *   <li>{@code location()} forces a full page load</li>
 *   <li>invalid/unsafe targets fail closed with {@code 400} and are never
 *       reflected in a header</li>
 * </ul>
 *
 * <p>Precognition validate-only requests never receive a redirect: when the
 * request carries the {@code Precognition-Validate-Only} header (and the
 * {@code Precognition} header), every redirect the controller produces is
 * replaced by a 204 response with {@code Precognition-Success: true}, and
 * any flash data written by the controller is drained so it does not leak
 * into the next visit (Laravel's {@code HandlePrecognitionRequests}
 * middleware parity).</p>
 */
@ApplicationScoped
public class RedirectProcessor {

    private final CurrentVertxRequest currentVertxRequest;
    private final FlashStore flashStore;
    private final ReactiveResponseWriter reactiveWriter;

    @Inject
    public RedirectProcessor(CurrentVertxRequest currentVertxRequest, FlashStore flashStore,
                             ReactiveResponseWriter reactiveWriter) {
        this.currentVertxRequest = currentVertxRequest;
        this.flashStore = flashStore;
        this.reactiveWriter = reactiveWriter;
    }

    public RedirectProcessor(CurrentVertxRequest currentVertxRequest, FlashStore flashStore) {
        this(currentVertxRequest, flashStore, new ReactiveResponseWriter());
    }

    /**
     * Redirect to a URL (plain 302 for GET, 303 otherwise).
     *
     * @param url the target URL
     * @return the redirect response as a Uni
     */
    public Uni<Object> process(String url) {
        return process(url, false);
    }

    /**
     * Redirect to a URL, optionally forcing a full page visit.
     *
     * @param url      the target URL
     * @param fullPage when {@code true} and the request is an Inertia
     *                 request, a 409 conflict response is returned
     * @return the redirect or conflict response as a Uni
     */
    public Uni<Object> process(String url, boolean fullPage) {
        return Uni.createFrom().deferred(() -> reactiveWriter.write(
            build(url, 302, java.util.Map.of(), fullPage)));
    }

    /**
     * Redirect to a URL with extra headers.
     *
     * @param url     the target URL
     * @param headers additional response headers
     * @return the redirect or conflict response as a Uni
     */
    public Uni<Object> process(String url, Map<String, String> headers) {
        return Uni.createFrom().deferred(() -> reactiveWriter.write(
            build(url, 302, headers, false)));
    }

    /**
     * Redirect outside of the Inertia application (full page navigation).
     *
     * @param url the external target URL
     * @return the redirect response as a Uni
     */
    public Uni<Object> external(String url) {
        return Uni.createFrom().deferred(() -> reactiveWriter.write(
            build(url, 302, java.util.Map.of(), false)));
    }

    /**
     * Force a full browser navigation to {@code url}. Unlike
     * {@link #external(String)} this applies to same-origin URLs too: an
     * Inertia visit always receives 409 + {@code X-Inertia-Location}, while a
     * plain request receives a normal 302 with {@code Location}.
     */
    public Uni<Object> location(String url) {
        return Uni.createFrom().deferred(() -> reactiveWriter.write(locationSync(url)));
    }

    /** Synchronous counterpart of {@link #location(String)}. */
    public Response locationSync(String url) {
        return build(url, 302, java.util.Map.of(), true);
    }

    /**
     * Redirect back to the previous page (from the {@code Referer}
     * header), falling back to {@code /} when unknown.
     *
     * @return the redirect response as a Uni
     */
    public Uni<Object> back() {
        return back("/");
    }

    /**
     * Redirect back to the previous page with a custom fallback.
     *
     * @param fallback URL used when no referer is available
     * @return the redirect response as a Uni
     */
    public Uni<Object> back(String fallback) {
        return back0(fallback, -1, java.util.Map.of());
    }

    /**
     * Redirect back with a forced HTTP status.
     *
     * @param status   the response status to force
     * @param fallback URL used when no referer is available
     * @return the redirect response as a Uni
     */
    public Uni<Object> back(int status, String fallback) {
        return back0(fallback, status, java.util.Map.of());
    }

    /**
     * Redirect back with extra response headers.
     *
     * @param status  the response status to force
     * @param headers additional response headers
     * @return the redirect response as a Uni
     */
    public Uni<Object> back(int status, Map<String, String> headers) {
        return back0("/", status, headers);
    }

    /**
     * Redirect back with a forced status, extra headers and a fallback.
     *
     * @param status   the response status to force
     * @param headers  additional response headers
     * @param fallback URL used when no referer is available
     * @return the redirect response as a Uni
     */
    public Uni<Object> back(int status, Map<String, String> headers, String fallback) {
        return back0(fallback, status, headers);
    }

    private Uni<Object> back0(String fallback, int forcedStatus, Map<String, String> headers) {
        var effectiveFallback = (fallback != null && !fallback.isBlank()) ? fallback : "/";
        final var url = io.github.diovamny.inertia.core.protocol.RedirectClassifier.refererOr(
            getRefererUrl(), effectiveFallback);
        var status = forcedStatus > 0 ? forcedStatus : 302;
        return Uni.createFrom().deferred(() -> reactiveWriter.write(build(url, status, headers, false)));
    }

    // ========================================================================
    // Synchronous API (new)
    // ========================================================================

    /**
     * Redirect to a URL (plain 302 for GET, 303 otherwise) synchronously.
     *
     * @param url the target URL
     * @return the redirect response
     */
    public Response processSync(String url) {
        return processSync(url, false);
    }

    /**
     * Redirect to a URL, optionally forcing a full page visit, synchronously.
     *
     * @param url      the target URL
     * @param fullPage when {@code true} and the request is an Inertia
     *                 request, a 409 conflict response is returned
     * @return the redirect or conflict response
     */
    public Response processSync(String url, boolean fullPage) {
        return build(url, 302, java.util.Map.of(), fullPage);
    }

    /**
     * Redirect to a URL with extra headers synchronously.
     *
     * @param url     the target URL
     * @param headers additional response headers
     * @return the redirect or conflict response
     */
    public Response processSync(String url, Map<String, String> headers) {
        return build(url, 302, headers, false);
    }

    /**
     * Redirect outside of the Inertia application synchronously.
     *
     * @param url the external target URL
     * @return the redirect response
     */
    public Response externalSync(String url) {
        return build(url, 302, java.util.Map.of(), false);
    }

    /**
     * Redirect back to the previous page (from the {@code Referer}
     * header), falling back to {@code /} when unknown, synchronously.
     *
     * @return the redirect response
     */
    public Response backSync() {
        return backSync("/");
    }

    /**
     * Redirect back to the previous page with a custom fallback, synchronously.
     *
     * @param fallback URL used when no referer is available
     * @return the redirect response
     */
    public Response backSync(String fallback) {
        return back0Sync(fallback, -1, java.util.Map.of());
    }

    /**
     * Redirect back with a forced HTTP status, synchronously.
     *
     * @param status   the response status to force
     * @param fallback URL used when no referer is available
     * @return the redirect response
     */
    public Response backSync(int status, String fallback) {
        return back0Sync(fallback, status, java.util.Map.of());
    }

    /**
     * Redirect back with extra response headers, synchronously.
     *
     * @param status  the response status to force
     * @param headers additional response headers
     * @return the redirect response
     */
    public Response backSync(int status, Map<String, String> headers) {
        return back0Sync("/", status, headers);
    }

    /**
     * Redirect back with a forced status, extra headers and a fallback, synchronously.
     *
     * @param status   the response status to force
     * @param headers  additional response headers
     * @param fallback URL used when no referer is available
     * @return the redirect response
     */
    public Response backSync(int status, Map<String, String> headers, String fallback) {
        return back0Sync(fallback, status, headers);
    }

    private Response back0Sync(String fallback, int forcedStatus, Map<String, String> headers) {
        var effectiveFallback = (fallback != null && !fallback.isBlank()) ? fallback : "/";
        final var url = io.github.diovamny.inertia.core.protocol.RedirectClassifier.refererOr(
            getRefererUrl(), effectiveFallback);
        var status = forcedStatus > 0 ? forcedStatus : 302;
        return build(url, status, headers, false);
    }

    /**
     * Build the response from the centralized redirect decision.
     *
     * @param url      target, may be {@code null}
     * @param status   application-produced status
     * @param headers  extra headers
     * @param fullPage whether a full page load was forced
     * @return the JAX-RS response
     */
    private Response build(String url, int status, Map<String, String> headers, boolean fullPage) {
        var target = url == null || url.isBlank() ? "/" : url;
        if (isPrecognitionValidateOnly()) {
            // Do not drain flash here: messages written before a validate-only
            // request belong to the next real page, not to this empty response.
            return Response.status(Response.Status.NO_CONTENT)
                .header("Precognition", "true")
                .header("Precognition-Success", "true")
                .build();
        }

        var decision = io.github.diovamny.inertia.core.protocol.RedirectClassifier.classify(
            currentMethod(), status, isInertiaRequest(), isPrefetch(), fullPage,
            target, currentScheme(), currentAuthority());

        return switch (decision.kind()) {
            case REJECTED -> Response.status(Response.Status.BAD_REQUEST).build();
            case CONFLICT_LOCATION -> {
                var builder = Response.status(Response.Status.CONFLICT)
                    .header("X-Inertia-Location", decision.location())
                    .header("Vary", "X-Inertia");
                applyHeaders(builder, headers);
                yield builder.build();
            }
            case CONFLICT_REDIRECT -> {
                var builder = Response.status(Response.Status.CONFLICT)
                    .header("X-Inertia-Redirect", decision.location())
                    .header("Vary", "X-Inertia");
                applyHeaders(builder, headers);
                yield builder.build();
            }
            case LOCATION -> {
                var builder = Response.status(decision.status())
                    .header("Vary", "X-Inertia");
                if (decision.location() != null) {
                    builder.header("Location", decision.location());
                }
                applyHeaders(builder, headers);
                yield builder.build();
            }
        };
    }

    private boolean isPrecognitionValidateOnly() {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var precognition = InertiaContextLocals.get(ctx, "inertia-precognition");
            var fields = InertiaContextLocals.get(ctx, "inertia-precognition-validate-fields");
            if (precognition != null || fields != null) {
                return Boolean.TRUE.equals(precognition) && fields != null;
            }
        }
        var request = resolveRequest();
        if (request == null) return false;
        return "true".equalsIgnoreCase(request.getHeader("Precognition"))
            && request.getHeader("Precognition-Validate-Only") != null;
    }

    private void applyHeaders(Response.ResponseBuilder builder, Map<String, String> headers) {
        if (headers == null) return;
        for (var entry : headers.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) continue;
            builder.header(entry.getKey(), entry.getValue());
        }
    }

    private boolean isInertiaRequest() {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var val = InertiaContextLocals.get(ctx, "inertia-request");
            if (val != null) return Boolean.TRUE.equals(val);
        }
        var request = resolveRequest();
        if (request != null) {
            var header = request.getHeader("X-Inertia");
            return "true".equalsIgnoreCase(header) || Boolean.parseBoolean(header);
        }
        return false;
    }

    private boolean isPrefetch() {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var val = InertiaContextLocals.get(ctx, "inertia-prefetch");
            if (val != null) return Boolean.TRUE.equals(val);
        }
        var request = resolveRequest();
        return request != null && "true".equalsIgnoreCase(request.getHeader("X-Inertia-Prefetch"));
    }

    private String currentMethod() {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var method = InertiaContextLocals.get(ctx, "request-method");
            if (method != null) return String.valueOf(method);
        }
        var request = resolveRequest();
        return request != null ? request.method().name() : null;
    }

    private String currentScheme() {
        var request = resolveRequest();
        return request != null ? request.scheme() : null;
    }

    private String currentAuthority() {
        var request = resolveRequest();
        if (request == null || request.authority() == null) return null;
        return request.authority().toString();
    }

    private String getRefererUrl() {
        var ctx = Vertx.currentContext();
        if (ctx != null) {
            var referer = InertiaContextLocals.get(ctx, "referer-url");
            if (referer != null) return (String) referer;
        }
        var request = resolveRequest();
        if (request != null) {
            return request.getHeader("Referer");
        }
        return null;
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
}
