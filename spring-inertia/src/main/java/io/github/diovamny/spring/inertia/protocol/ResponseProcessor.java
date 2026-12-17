package io.github.diovamny.spring.inertia.protocol;

import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.context.annotation.RequestScope;

import io.github.diovamny.spring.inertia.api.InertiaResponse;
import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.spring.inertia.internal.InertiaImpl;
import io.github.diovamny.spring.inertia.internal.InertiaRequestContext;
import io.github.diovamny.inertia.core.guardrail.GuardrailViolation;
import io.github.diovamny.inertia.core.guardrail.PropGuardrail;
import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.spring.inertia.renderer.HtmlRenderer;
import io.github.diovamny.inertia.core.spi.JsonProvider;

/**
 * Turns a {@link PageObject} into the final HTTP response:
 *
 * <ul>
 *   <li>non-Inertia visits get the rendered HTML (SSR when enabled)</li>
 *   <li>precognition visits answer 204 (validate-only) or 422 (errors)</li>
 *   <li>asset version mismatches answer 409 + {@code X-Inertia-Location}</li>
 *   <li>regular Inertia visits get the page JSON with the protocol headers</li>
 *   <li>mutating requests that redirect use 303 See Other (handled by RedirectProcessor)</li>
 * </ul>
 */
@RequestScope
public class ResponseProcessor {

    private static final org.slf4j.Logger LOG =
        org.slf4j.LoggerFactory.getLogger(ResponseProcessor.class);

    private final PageObjectBuilder pageObjectBuilder;
    private final JsonProvider jsonProvider;
    private final HtmlRenderer htmlRenderer;
    private final InertiaProperties properties;

    private io.github.diovamny.spring.inertia.metrics.InertiaMetrics metrics
        = io.github.diovamny.spring.inertia.metrics.InertiaMetrics.noop();
    private boolean pageSizeHeadersEnabled;
    private PropGuardrail propGuardrail;

    public ResponseProcessor(PageObjectBuilder pageObjectBuilder, JsonProvider jsonProvider,
            HtmlRenderer htmlRenderer, InertiaProperties properties) {
        this.pageObjectBuilder = pageObjectBuilder;
        this.jsonProvider = jsonProvider;
        this.htmlRenderer = htmlRenderer;
        this.properties = properties;
    }

    /**
     * Attach the metrics recorder (called by auto-configuration; defaults to
     * a no-op so plain unit tests stay silent).
     */
    public void setMetrics(io.github.diovamny.spring.inertia.metrics.InertiaMetrics metrics) {
        if (metrics != null) {
            this.metrics = metrics;
        }
    }

    /** Enable development-only {@code X-Inertia-Page-Bytes} response headers. */
    public void setPageSizeHeadersEnabled(boolean enabled) {
        this.pageSizeHeadersEnabled = enabled;
    }

    /** Attach the prop guardrail for a final check on the serialized page. */
    public void setPropGuardrail(PropGuardrail propGuardrail) {
        this.propGuardrail = propGuardrail;
    }

    private void applyPropGuardrail(PageObject page) {
        if (propGuardrail == null) {
            return;
        }
        for (var violation : propGuardrail.inspect(page.component(), page.props())) {
            if (violation.severity() == GuardrailViolation.ViolationSeverity.ERROR) {
                throw new InertiaJpaSerializationException(
                    "[" + violation.code() + "] " + violation.message()
                        + "\nRemediation: " + violation.remediationAdvice());
            }
            LOG.warn("[{}] {}\nRemediation: {}", violation.code(), violation.message(),
                violation.remediationAdvice());
        }
    }

    /**
     * Build and serialize a page object for the given component and props.
     *
     * @param component the frontend component
     * @param props     the page props
     * @return the final response
     */
    public ResponseEntity<String> process(String component, Map<String, Object> props) {
        var page = pageObjectBuilder.build(component, props, properties.isAlwaysIncludeErrors());
        return process(page);
    }

    /**
     * Serialize a page object, honoring the visit type.
     *
     * @param page the page object
     * @return the final response
     */
    public ResponseEntity<String> process(PageObject page) {
        InertiaRequestContext.set(PageObjectBuilder.CONTEXT_LAST_PAGE, page);
        var sample = metrics.startRender();
        var type = InertiaRequestContext.isInertiaRequest() ? "json" : "html";
        try {
            return processInternal(page);
        } finally {
            metrics.stopRender(sample, page.component(), type);
        }
    }

    private ResponseEntity<String> processInternal(PageObject page) {
        if (!InertiaRequestContext.isInertiaRequest()) {
            return renderHtml(page);
        }
        if (InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_PRECOGNITION) != null) {
            return precognition(page);
        }
        if (Boolean.TRUE.equals(InertiaRequestContext.get(PageObjectBuilder.CONTEXT_VERSION_MISMATCH))) {
            return versionMismatch(page);
        }
        var status = pageStatus();
        return serialize(page, status);
    }

    /**
     * Serialize a page object as an Inertia JSON response.
     *
     * @param page   the page object
     * @param status the HTTP status of the response
     * @return the JSON response
     */
    public InertiaResponse serialize(PageObject page, int status) {
        // Final check: chained InertiaRender.defer(...) may resolve a prop into
        // an already-built PageObject after PageObjectBuilder ran.
        applyPropGuardrail(page);
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Inertia", "true");
        headers.set("X-Inertia-Component", page.component());
        if (page.version() != null) {
            headers.set("X-Inertia-Version", page.version());
        }
        var partialComponent = InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_PARTIAL_COMPONENT);
        if (partialComponent != null) {
            headers.set("X-Inertia-Partial-Component", String.valueOf(partialComponent));
        }
        // Vary by Inertia headers that affect the response (additive, Rails parity)
        io.github.diovamny.spring.inertia.util.VaryHeaderUtil.addTo(headers,
            "X-Inertia", "X-Inertia-Version", "X-Inertia-Partial-Component",
            "X-Inertia-Partial-Data", "X-Inertia-Partial-Except");
        applyCustomHeaders(headers);
        var rawJson = jsonProvider.toJson(page);
        var body = io.github.diovamny.inertia.core.security.PageSizeGuard.check(
            rawJson, properties.getMaxPageBytes(), properties.getPageSizeWarningBytes(),
            page.component(), metrics);
        if (pageSizeHeadersEnabled) {
            headers.set("X-Inertia-Page-Bytes",
                Long.toString(io.github.diovamny.inertia.core.security.PageSizeGuard.utf8Bytes(rawJson)));
        }
        return new InertiaResponse(HttpStatusCode.valueOf(status), headers, body);
    }

    @SuppressWarnings("unchecked")
    private ResponseEntity<String> renderHtml(PageObject page) {
        var headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "html", java.nio.charset.StandardCharsets.UTF_8));
        io.github.diovamny.spring.inertia.util.VaryHeaderUtil.addTo(headers, "X-Inertia");
        applyCustomHeaders(headers);
        var stored = InertiaRequestContext.get(InertiaImpl.CONTEXT_VIEW_DATA);
        Map<String, Object> viewData = stored instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
        return ResponseEntity.status(pageStatus()).headers(headers).body(htmlRenderer.render(page, viewData));
    }

    private ResponseEntity<String> precognition(PageObject page) {
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Inertia", "true");
        headers.set("Precognition", "true");   // P1-5
        io.github.diovamny.spring.inertia.util.VaryHeaderUtil.addTo(headers, "X-Inertia", "Precognition");

        // (a) Evaluate CONTEXT_ERRORS before validateFields: failed
        // validation is a 422 even when Precognition-Validate-Only is present.
        var errors = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_ERRORS);
        boolean hasErrors = errors instanceof Map<?, ?> map ? !map.isEmpty() : errors != null;
        if (hasErrors) {
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).headers(headers)
                .body(jsonProvider.toJson(Map.of("errors", errors)));
        }

        if (InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_PRECOGNITION_VALIDATE_FIELDS) != null) {
            return ResponseEntity.noContent().headers(headers).build();   // `applyPrecognition` -> 204
        }

        return ResponseEntity.noContent().headers(headers).build();   // `applyPrecognition` converts successful -> 204
    }

    private ResponseEntity<String> versionMismatch(PageObject page) {
        var headers = new HttpHeaders();
        // H06: the conflict is a navigation directive, so X-Inertia-Location
        // is absolute (origin + prefix + original path/query) while page.url
        // itself stays request-relative.
        var request = InertiaRequestContext.request();
        var origin = properties.getServerOrigin();
        headers.set("X-Inertia-Location", request != null
            ? io.github.diovamny.inertia.core.protocol.PublicUrl.conflict(
                origin, scheme(), authority(), conflictRequestUrl())
            : page.url());
        headers.set("X-Inertia-Version", page.version() != null ? page.version() : "");
        io.github.diovamny.spring.inertia.util.VaryHeaderUtil.addTo(
            headers, "X-Inertia", "X-Inertia-Version");
        applyCustomHeaders(headers);
        return ResponseEntity.status(HttpStatus.CONFLICT).headers(headers).build();
    }

    /** Request scheme; null when no request is bound. */
    private String scheme() {
        var request = InertiaRequestContext.request();
        return request != null ? request.getScheme() : null;
    }

    /** Request authority {@code host[:port]}; null when no request is bound. */
    private String authority() {
        var request = InertiaRequestContext.request();
        if (request == null) {
            return null;
        }
        var host = request.getServerName();
        if (host == null || host.isBlank()) {
            return null;
        }
        var port = request.getServerPort();
        return host.indexOf(':') >= 0 ? "[" + host + "]:" + port : host + ":" + port;
    }

    /** Original request path plus its raw (already encoded) query string. */
    private String conflictRequestUrl() {
        var request = InertiaRequestContext.request();
        if (request == null) {
            return null;
        }
        var uri = request.getRequestURI();
        var query = request.getQueryString();
        return query != null && !query.isBlank() ? uri + "?" + query : uri;
    }

    private int pageStatus() {
        var stored = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_PAGE_STATUS);
        return stored instanceof Integer status ? status : 200;
    }

    @SuppressWarnings("unchecked")
    private void applyCustomHeaders(HttpHeaders headers) {
        var stored = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_CUSTOM_HEADERS);
        if (stored instanceof Map<?, ?> map) {
            for (var entry : ((Map<String, String>) map).entrySet()) {
                headers.set(entry.getKey(), entry.getValue());
            }
        }
    }
}
