package io.github.diovamny.spring.inertia.protocol;

import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.context.annotation.RequestScope;

import io.github.diovamny.spring.inertia.api.InertiaRedirect;
import io.github.diovamny.spring.inertia.internal.InertiaRequestContext;
import io.github.diovamny.inertia.core.spi.FlashStore;

/**
 * Builds the redirect responses of the visit:
 *
 * <ul>
 *   <li>302 for GET, 303 for state-changing requests</li>
 *   <li>full-page redirects on Inertia visits become 409 +
 *       {@code X-Inertia-Location} so the client performs the navigation
 *       itself</li>
 *   <li>fragment redirects on Inertia visits become 409 +
 *       {@code X-Inertia-Redirect}</li>
 *   <li>{@code location()} forces a full page load</li>
 * </ul>
 */
@RequestScope
public class RedirectProcessor {

    private final FlashStore flashStore;

    public RedirectProcessor(FlashStore flashStore) {
        this.flashStore = flashStore;
    }

    /**
     * Redirect to a URL; on state-changing visits a 303 is issued.
     *
     * @param url      the target URL
     * @param fullPage force a full page load
     * @return the redirect response
     */
    public InertiaRedirect redirect(String url, boolean fullPage) {
        try {
            url = io.github.diovamny.inertia.core.security.RedirectTargets.check(url);
        } catch (IllegalArgumentException rejected) {
            return rejected();
        }
        // Status/shape decided in inertia-core (RedirectClassifier); this
        // class only builds the framework response around the decision.
        var decision = io.github.diovamny.inertia.core.protocol.RedirectClassifier.classify(
            isGet(), isInertiaRequest(), isPrefetch(), url, fullPage, false);
        return switch (decision.kind()) {
            case CONFLICT_REDIRECT -> {
                var headers = new HttpHeaders();
                headers.set("X-Inertia-Redirect", decision.location());
                yield new InertiaRedirect(HttpStatus.CONFLICT, headers, null, flashStore);
            }
            case CONFLICT_LOCATION ->
                back(HttpStatus.CONFLICT.value(), Map.of(), decision.location(), true);
            default -> back(decision.status(), Map.of(), decision.location(), false);
        };
    }

    /**
     * Redirect back to the referer, defaulting to {@code /}.
     *
     * @return the redirect response
     */
    public InertiaRedirect back() {
        return back(302, Map.of());
    }

    /**
     * Redirect back to the referer with a fallback URL.
     *
     * @param fallback used when no referer is present
     * @return the redirect response
     */
    public InertiaRedirect back(String fallback) {
        return back(302, Map.of(), fallback, true);
    }

    /**
     * Redirect back to the referer with the given status and custom headers.
     *
     * @param status  the HTTP status
     * @param headers extra response headers
     * @return the redirect response
     */
    public InertiaRedirect back(int status, Map<String, String> headers) {
        return back(status, headers, refererOrDefault("/"), false);
    }

    /**
     * Redirect back to the referer (or fallback) with the given status and
     * custom headers.
     *
     * @param status   the HTTP status
     * @param headers  extra response headers
     * @param fallback used when no referer is present
     * @return the redirect response
     */
    public InertiaRedirect back(int status, Map<String, String> headers, String fallback) {
        return back(status, headers, refererOrDefault(fallback), true);
    }

    /**
     * Force a full page load to the given URL.
     *
     * @param url the target URL
     * @return the redirect response
     */
    public InertiaRedirect location(String url) {
        try {
            url = io.github.diovamny.inertia.core.security.RedirectTargets.check(url);
        } catch (IllegalArgumentException rejected) {
            return rejected();
        }
        // Reuse back(..., fullPage=true) so plain visits get a usable Location
        // header while Inertia visits keep 409 + X-Inertia-Location. Flash is
        // still chained through the returned InertiaRedirect in both cases.
        return back(HttpStatus.FOUND.value(), Map.of(), url, true);
    }

    private InertiaRedirect back(int status, Map<String, String> headers, String url, boolean fullPage) {
        if (url == null || url.isBlank()) {
            url = "/";
        }
        try {
            url = io.github.diovamny.inertia.core.security.RedirectTargets.check(url);
        } catch (IllegalArgumentException rejected) {
            return rejected();
        }
        var httpHeaders = new HttpHeaders();
        headers.forEach(httpHeaders::set);
        if (fullPage) {
            httpHeaders.set("X-Inertia-Location", url);
            if (isInertiaRequest()) {
                return new InertiaRedirect(HttpStatus.CONFLICT, httpHeaders, null, flashStore);
            }
            httpHeaders.set("Location", url);
            return new InertiaRedirect(HttpStatusCode.valueOf(status), httpHeaders, null, flashStore);
        }
        httpHeaders.set("Location", url);
        return new InertiaRedirect(HttpStatusCode.valueOf(status), httpHeaders, null, flashStore);
    }

    /**
     * Fail-closed rejection for malicious redirect targets: {@code 400} with
     * no {@code Location} header ever emitted (Quarkus reaches the same
     * outcome via {@code ErrorResponseFactory#statusFor}).
     */
    private InertiaRedirect rejected() {
        return new InertiaRedirect(HttpStatus.BAD_REQUEST, new HttpHeaders(), null, flashStore);
    }

    private static String refererOrDefault(String fallback) {
        return io.github.diovamny.inertia.core.protocol.RedirectClassifier.refererOr(
            InertiaRequestContext.header("Referer"), fallback);
    }

    private static boolean isGet() {
        return "GET".equalsIgnoreCase(InertiaRequestContext.method());
    }

    private static boolean isInertiaRequest() {
        return InertiaRequestContext.isInertiaRequest();
    }

    private static boolean isPrefetch() {
        return "true".equals(InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_PREFETCH));
    }
}
