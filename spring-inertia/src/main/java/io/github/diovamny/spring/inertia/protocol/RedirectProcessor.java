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
 * Builds the redirect responses of the visit. Status codes, external
 * classification and conflict shapes are all decided in inertia-core
 * ({@code UrlIdentity} + {@code RedirectClassifier}); this class only builds
 * the Spring response around that decision:
 *
 * <ul>
 *   <li>{@code 301}/{@code 302} on a method that requires See Other
 *       ({@code PUT}, {@code PATCH}, {@code DELETE}, {@code QUERY}) becomes
 *       {@code 303}; {@code POST} keeps its historical {@code 303}
 *       normalization</li>
 *   <li>validated external HTTP(S) redirects on an Inertia visit become
 *       {@code 409 + X-Inertia-Location} for {@code 301}/{@code 302}/
 *       {@code 303}; {@code 307}/{@code 308} stay intact</li>
 *   <li>same-origin fragment redirects on an Inertia visit become
 *       {@code 409 + X-Inertia-Redirect}</li>
 *   <li>{@code location()} forces a full page load</li>
 *   <li>invalid/unsafe targets are rejected with {@code 400} and never
 *       reflected in a header</li>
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
        return decide(url, HttpStatus.FOUND.value(), fullPage);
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
        return back(302, Map.of(), fallback);
    }

    /**
     * Redirect back to the referer with the given status and custom headers.
     *
     * @param status  the HTTP status
     * @param headers extra response headers
     * @return the redirect response
     */
    public InertiaRedirect back(int status, Map<String, String> headers) {
        return back(status, headers, "/");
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
        var effectiveFallback = (fallback != null && !fallback.isBlank()) ? fallback : "/";
        var url = io.github.diovamny.inertia.core.protocol.RedirectClassifier.refererOr(
            InertiaRequestContext.header("Referer"), effectiveFallback);
        return build(status, headers, url, false);
    }

    /**
     * Force a full page load to the given URL.
     *
     * @param url the target URL
     * @return the redirect response
     */
    public InertiaRedirect location(String url) {
        return build(HttpStatus.FOUND.value(), Map.of(), url, true);
    }

    private InertiaRedirect decide(String url, int status, boolean fullPage) {
        return build(status, Map.of(), url, fullPage);
    }

    private InertiaRedirect build(int status, Map<String, String> headers, String url, boolean fullPage) {
        var target = url == null || url.isBlank() ? "/" : url;
        var request = InertiaRequestContext.request();
        var scheme = request != null ? request.getScheme() : null;
        var authority = authority(request);
        var decision = io.github.diovamny.inertia.core.protocol.RedirectClassifier.classify(
            InertiaRequestContext.method(), status, isInertiaRequest(), isPrefetch(), fullPage,
            target, scheme, authority);
        var httpHeaders = new HttpHeaders();
        headers.forEach((key, value) -> {
            if (key != null && value != null) {
                httpHeaders.set(key, value);
            }
        });
        return switch (decision.kind()) {
            case REJECTED -> new InertiaRedirect(HttpStatus.BAD_REQUEST, new HttpHeaders(), null, flashStore);
            case CONFLICT_LOCATION -> {
                httpHeaders.set("X-Inertia-Location", decision.location());
                yield new InertiaRedirect(HttpStatus.CONFLICT, httpHeaders, null, flashStore);
            }
            case CONFLICT_REDIRECT -> {
                httpHeaders.set("X-Inertia-Redirect", decision.location());
                yield new InertiaRedirect(HttpStatus.CONFLICT, httpHeaders, null, flashStore);
            }
            case LOCATION -> {
                if (decision.location() != null) {
                    httpHeaders.set("Location", decision.location());
                }
                yield new InertiaRedirect(HttpStatusCode.valueOf(decision.status()), httpHeaders, null, flashStore);
            }
        };
    }

    private static String authority(jakarta.servlet.http.HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        var host = request.getServerName();
        var port = request.getServerPort();
        if (host == null || host.isBlank()) {
            return null;
        }
        return host.indexOf(':') >= 0 ? "[" + host + "]:" + port : host + ":" + port;
    }

    private static boolean isInertiaRequest() {
        return InertiaRequestContext.isInertiaRequest();
    }

    private static boolean isPrefetch() {
        return "true".equals(InertiaRequestContext.get(InertiaHeaderExtractor.CONTEXT_PREFETCH));
    }
}
