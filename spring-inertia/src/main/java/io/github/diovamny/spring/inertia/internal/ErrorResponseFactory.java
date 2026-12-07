package io.github.diovamny.spring.inertia.internal;

import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.spring.inertia.protocol.InertiaHeaderExtractor;
import io.github.diovamny.spring.inertia.protocol.PageObjectBuilder;
import io.github.diovamny.spring.inertia.spi.ErrorMapper;
import io.github.diovamny.spring.inertia.util.VaryHeaderUtil;
import io.github.diovamny.spring.inertia.version.VersionProvider;
import io.github.diovamny.inertia.core.spi.JsonProvider;

/**
 * Produces the default error response for exceptions that reach the
 * validation/error handlers: an Inertia error page for Inertia visits, or the
 * standard framework response otherwise, and always the response produced by a
 * registered {@link ErrorMapper}.
 *
 * <p>Inertia responses are JSON with {@code X-Inertia: true} and an additive
 * {@code Vary: X-Inertia}. Plain requests never receive those Inertia-specific
 * values. The current request is classified from the HTTP request when the
 * Inertia interceptor has not run yet, so errors raised before it keep the
 * right shape.</p>
 *
 * <p>In production mode, error messages are replaced with a generic message
 * to avoid leaking internal details. Set {@code inertia.error-details-enabled}
 * to {@code true} to include exception messages in error responses.</p>
 *
 * <p>The page version is authoritative: it comes from the request's
 * {@code CONTEXT_PAGE_VERSION} (set while building the page) or the injected
 * {@link VersionProvider}. The client-supplied {@code X-Inertia-Version} is
 * never used as the server version.</p>
 */
public class ErrorResponseFactory {

    /** Request attribute holding the {@link ErrorMapper} of the visit. */
    public static final String CONTEXT_KEY = "inertia-error-mapper";

    private final JsonProvider jsonProvider;
    private final String component;
    private final int status;
    private final boolean errorDetailsEnabled;
    private final VersionProvider versionProvider;

    public ErrorResponseFactory(JsonProvider jsonProvider, InertiaProperties properties) {
        this(jsonProvider, properties, null);
    }

    public ErrorResponseFactory(JsonProvider jsonProvider, InertiaProperties properties,
            VersionProvider versionProvider) {
        this.jsonProvider = jsonProvider;
        this.component = properties.getErrorComponent();
        this.status = properties.getErrorStatus();
        this.errorDetailsEnabled = properties.isErrorDetailsEnabled();
        this.versionProvider = versionProvider;
    }

    /**
     * Build the error response for the given exception.
     *
     * @param error the server-side exception
     * @return a 500 (or mapped) {@link ResponseEntity} carrying the page JSON
     */
    public ResponseEntity<String> map(Throwable error) {
        var custom = InertiaRequestContext.get(CONTEXT_KEY);
        if (custom instanceof ErrorMapper mapper) {
            var mapped = mapper.map(error);
            if (mapped != null) {
                return ResponseEntity.status(mapped.getStatusCode())
                    .headers(mapped.getHeaders())
                    .body(mapped.getBody() != null ? String.valueOf(mapped.getBody()) : null);
            }
        }
        if (!isErrorResponseExpected()) {
            return ResponseEntity.status(status).body(createErrorPage(error));
        }
        return inertiaError(status, createErrorPage(error));
    }

    /**
     * Build the 404 response for a missing route or static resource: silent
     * for plain visits, an Inertia error page with status 404 for X-Inertia
     * visits. A registered {@link ErrorMapper} wins over both defaults.
     *
     * @param error the missing-resource exception
     * @return the 404 response
     */
    public ResponseEntity<String> notFound(NoResourceFoundException error) {
        var custom = InertiaRequestContext.get(CONTEXT_KEY);
        if (custom instanceof ErrorMapper mapper) {
            var mapped = mapper.map(error);
            if (mapped != null) {
                return ResponseEntity.status(mapped.getStatusCode())
                    .headers(mapped.getHeaders())
                    .body(mapped.getBody() != null ? String.valueOf(mapped.getBody()) : null);
            }
        }
        if (!isErrorResponseExpected()) {
            return ResponseEntity.notFound().build();
        }
        return inertiaError(HttpStatus.NOT_FOUND.value(),
            createErrorPage(HttpStatus.NOT_FOUND.value(), HttpStatus.NOT_FOUND.getReasonPhrase()));
    }

    /**
     * Build an Inertia JSON error response: JSON body, {@code X-Inertia: true}
     * and an additive {@code Vary: X-Inertia}.
     *
     * @param statusCode the HTTP status
     * @param body       the page JSON
     * @return the response
     */
    public ResponseEntity<String> inertiaError(int statusCode, String body) {
        var headers = new HttpHeaders();
        headers.set("X-Inertia", "true");
        VaryHeaderUtil.addTo(headers, "X-Inertia");
        return ResponseEntity.status(statusCode)
            .headers(headers)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body);
    }

    /**
     * Build an error page object for a server-side exception.
     *
     * @param error the server-side exception
     * @return the JSON page payload
     */
    public String createErrorPage(Throwable error) {
        var message = errorDetailsEnabled ? String.valueOf(error) : "Internal Server Error";
        return createErrorPage(status, message);
    }

    /**
     * Build an error page object with the given status and message.
     *
     * @param status  the HTTP status of the error
     * @param message the error message
     * @return the JSON page payload
     */
    public String createErrorPage(int status, String message) {
        var uri = InertiaRequestContext.uri();
        var page = new PageObject(component, Map.of(
            "status", status,
            "message", message
        ), uri, serverVersion());
        return jsonProvider.toJson(page);
    }

    /**
     * Whether the current request expects a JSON error payload (i.e. an
     * Inertia request).
     *
     * @return {@code true} for Inertia visits
     */
    public boolean isErrorResponseExpected() {
        var inertia = InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_INERTIA);
        if (inertia != null) {
            return "true".equalsIgnoreCase(String.valueOf(inertia))
                || Boolean.parseBoolean(String.valueOf(inertia));
        }
        // Error raised before the Inertia interceptor: classify straight from
        // the HTTP request when one is bound.
        var request = InertiaRequestContext.request();
        if (request == null) {
            return false;
        }
        var header = request.getHeader("X-Inertia");
        return header != null && ("true".equalsIgnoreCase(header) || Boolean.parseBoolean(header));
    }

    private String serverVersion() {
        var pageVersion = InertiaRequestContext.get(PageObjectBuilder.CONTEXT_PAGE_VERSION);
        if (pageVersion != null) {
            return String.valueOf(pageVersion);
        }
        return versionProvider != null ? versionProvider.version() : null;
    }
}
