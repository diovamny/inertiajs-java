package io.github.diovamny.spring.inertia.renderer;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.inertia.core.spi.JsonProvider;

/**
 * Client for the Inertia SSR server: POSTs the page object and receives the
 * rendered {@code head}/{@code body} fragments.
 */
public class SsrClient {

    private final RestClient restClient;
    private final JsonProvider jsonProvider;
    private final Duration connectTimeout;
    private final Duration readTimeout;
    private io.github.diovamny.spring.inertia.metrics.InertiaMetrics metrics
        = io.github.diovamny.spring.inertia.metrics.InertiaMetrics.noop();

    /**
     * Attach the metrics recorder (called by auto-configuration; defaults to
     * a no-op so plain unit tests stay silent).
     */
    public void setMetrics(io.github.diovamny.spring.inertia.metrics.InertiaMetrics metrics) {
        if (metrics != null) {
            this.metrics = metrics;
        }
    }

    private final io.github.diovamny.inertia.core.ssr.SsrCircuitBreaker breaker;

    public SsrClient(InertiaProperties properties, JsonProvider jsonProvider) {
        this.jsonProvider = jsonProvider;
        this.breaker = new io.github.diovamny.inertia.core.ssr.SsrCircuitBreaker(
            Math.max(1, properties.getSsrBreakerFailureThreshold()),
            properties.getSsrBreakerCooldown() != null
                ? properties.getSsrBreakerCooldown().toMillis() : 30_000L,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        this.connectTimeout = properties.getSsrConnectTimeout();
        this.readTimeout = properties.getSsrReadTimeout();

        var requestFactory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(java.net.HttpURLConnection connection, String httpMethod) {
                try {
                    super.prepareConnection(connection, httpMethod);
                } catch (java.io.IOException e) {
                    throw new IllegalStateException("SSR connection setup failed", e);
                }
                // Never follow redirects to non-validated hosts (M5): a 3xx
                // from the sidecar becomes a CSR fallback, not a new request.
                connection.setInstanceFollowRedirects(false);
            }
        };
        if (connectTimeout != null) {
            requestFactory.setConnectTimeout((int) connectTimeout.toMillis());
        }
        if (readTimeout != null) {
            requestFactory.setReadTimeout((int) readTimeout.toMillis());
        }

        this.restClient = RestClient.builder()
            .baseUrl(properties.getSsrUrl())
            .requestFactory(requestFactory)
            .defaultStatusHandler(
                org.springframework.http.HttpStatusCode::is3xxRedirection,
                (request, response) -> {
                    throw new IllegalStateException(
                        "SSR sidecar must not redirect (CSR fallback instead)");
                })
            .build();
    }

    /**
     * Render a page object server-side.
     *
     * @param page the page object
     * @return the SSR result, or empty when the server is unavailable or times out
     */
    public Optional<SsrResult> render(PageObject page) {
        if (!breaker.allowRequest()) {
            return Optional.empty();
        }
        metrics.recordSsrRequest();
        try {
            // Read the raw body so sidecar diagnostics (browserApi /
            // sourceLocation) can be parsed alongside head/body without
            // depending on the JSON mapper's unknown-property policy.
            var raw = restClient.post()
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(jsonProvider.toJson(page))
                .retrieve()
                .body(String.class);
            var map = jsonProvider.fromJson(raw, java.util.Map.class);
            var result = toResult(map);
            logDiagnostics(result.diagnostics(), "success");
            breaker.recordSuccess();
            return Optional.ofNullable(result);
        } catch (Exception e) {
            // Structured server-side classification (H13); details never reach
            // the client, the renderer falls back to CSR. A non-2xx sidecar
            // status is carried on the exception so it classifies as
            // error-status, matching the Quarkus adapter (A03).
            var classified = (e instanceof org.springframework.web.client.HttpClientErrorException clientError)
                    ? io.github.diovamny.inertia.core.ssr.SsrFailureClassifier.classifyHttpStatus(
                        clientError.getStatusCode().value())
                    : (e instanceof org.springframework.web.client.HttpServerErrorException serverError)
                    ? io.github.diovamny.inertia.core.ssr.SsrFailureClassifier.classifyHttpStatus(
                        serverError.getStatusCode().value())
                    : io.github.diovamny.inertia.core.ssr.SsrFailureClassifier.classify(e);
            // A failing sidecar may still report diagnostics in its error body.
            // Preserve them in the server-side log only (never in the page).
            if (e instanceof org.springframework.web.client.HttpStatusCodeException statusError) {
                try {
                    var errorMap = jsonProvider.fromJson(statusError.getResponseBodyAsString(), java.util.Map.class);
                    logDiagnostics(diagnosticsFrom(errorMap), "error-status");
                } catch (Exception ignored) {
                    // The error body is not required to be JSON.
                }
            }
            org.slf4j.LoggerFactory.getLogger(SsrClient.class)
                .warn("SSR fallback (type={}, hint={})", classified.type(), classified.hint());
            breaker.recordFailure();
            metrics.recordSsrFailure();
            return Optional.empty();
        }
    }

    /**
     * The shared circuit breaker (exposed for health reporting).
     */
    public io.github.diovamny.inertia.core.ssr.SsrCircuitBreaker circuitBreaker() {
        return breaker;
    }

    /** Build a typed result from the parsed sidecar JSON object. */
    @SuppressWarnings("unchecked")
    static SsrResult toResult(java.util.Map<String, Object> map) {
        if (map == null) {
            return new SsrResult(java.util.List.of(), "", io.github.diovamny.inertia.core.ssr.SsrDiagnostics.EMPTY);
        }
        var head = new java.util.ArrayList<String>();
        var rawHead = map.get("head");
        if (rawHead instanceof Iterable<?> items) {
            for (var item : items) {
                if (item != null) head.add(String.valueOf(item));
            }
        } else if (rawHead != null) {
            head.add(String.valueOf(rawHead));
        }
        var body = map.get("body") != null ? String.valueOf(map.get("body")) : "";
        return new SsrResult(head, body, diagnosticsFrom(map));
    }

    /**
     * Extract optional {@code browserApi}/{@code sourceLocation} from either
     * top level or a nested {@code diagnostics} object. Server-side only.
     */
    @SuppressWarnings("unchecked")
    static io.github.diovamny.inertia.core.ssr.SsrDiagnostics diagnosticsFrom(
            java.util.Map<String, Object> map) {
        if (map == null) {
            return io.github.diovamny.inertia.core.ssr.SsrDiagnostics.EMPTY;
        }
        var browserApi = map.get("browserApi");
        var sourceLocation = map.get("sourceLocation");
        Object diagnostics = map.get("diagnostics");
        if (diagnostics instanceof java.util.Map<?, ?> nested) {
            @SuppressWarnings("unchecked")
            var nestedMap = (java.util.Map<String, Object>) nested;
            if (browserApi == null) browserApi = nestedMap.get("browserApi");
            if (sourceLocation == null) sourceLocation = nestedMap.get("sourceLocation");
        }
        return io.github.diovamny.inertia.core.ssr.SsrDiagnostics.of(
            browserApi != null ? String.valueOf(browserApi) : null,
            sourceLocation != null ? String.valueOf(sourceLocation) : null);
    }

    private static void logDiagnostics(io.github.diovamny.inertia.core.ssr.SsrDiagnostics details, String phase) {
        if (details.present()) {
            // Diagnostic details stay on the server; they are never appended
            // to the rendered HTML or the data-page payload (A03.5).
            org.slf4j.LoggerFactory.getLogger(SsrClient.class)
                .info("SSR sidecar diagnostics ({}): {}", phase, details);
        }
    }

    /**
     * Payload returned by the SSR server.
     *
     * @param head        HTML fragments for the document head
     * @param body        HTML fragments for the app element
     * @param diagnostics optional sidecar diagnostic details (server-side only)
     */
    public record SsrResult(List<String> head, String body,
                            io.github.diovamny.inertia.core.ssr.SsrDiagnostics diagnostics) {

        /**
         * Convenience constructor without diagnostics (public entry).
         */
        public SsrResult(List<String> head, String body) {
            this(head, body, io.github.diovamny.inertia.core.ssr.SsrDiagnostics.EMPTY);
        }

        /**
         * The head fragments joined into one HTML snippet.
         *
         * @return the joined head
         */
        public String headHtml() {
            return head != null ? String.join("", head) : "";
        }

        /**
         * Full constructor tolerating a {@code null} body / diagnostics.
         */
        public SsrResult {
            if (body == null) body = "";
            if (diagnostics == null) diagnostics = io.github.diovamny.inertia.core.ssr.SsrDiagnostics.EMPTY;
        }
    }
}
