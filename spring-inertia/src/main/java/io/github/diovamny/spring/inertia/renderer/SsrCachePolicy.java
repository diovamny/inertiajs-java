package io.github.diovamny.spring.inertia.renderer;

import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Per-request SSR cache override, set via
 * {@code inertia.render(...).enableSsrCache(ttl)}. When absent the global
 * {@code inertia.ssr-cache-*} settings apply. Registered request-scoped.
 *
 * <p>Besides the TTL, the policy carries the SSR cache <em>identity context</em>
 * (A03.3). It is folded into the cache key together with the page JSON so that
 * two sessions, locales or users never share a personalized SSR fragment.
 * Public pages use {@code ""} and still share one entry. The context is
 * derived from the current request when not explicitly set; a session id is
 * hashed, never stored verbatim. Setting it to {@link #NO_CACHE} omits caching
 * for a response that cannot be isolated.</p>
 */
public class SsrCachePolicy {

    /** Sentinel identity context: skip SSR caching for this render. */
    public static final String NO_CACHE = "\u0000NO_CACHE";

    private Long ttlMillis;
    private String identityContext;

    /**
     * Override the cache TTL for the current render ({@code null} clears).
     */
    public void setTtlMillis(Long ttlMillis) {
        this.ttlMillis = ttlMillis;
    }

    /**
     * The per-render TTL override in millis, or {@code null} when unset.
     */
    public Long ttlMillis() {
        return ttlMillis;
    }

    /**
     * Explicitly set the identity context (hash of session/user id, locale,
     * or any dimension the sidecar can see but that is not in the page JSON).
     * {@code null} clears the override and resumes request derivation.
     */
    public void setIdentityContext(String identityContext) {
        this.identityContext = identityContext;
    }

    /**
     * Identity dimension for the cache key. Never {@code null}: an empty value
     * means a public/shared page.
     */
    public String identityContext() {
        if (identityContext != null) {
            return identityContext;
        }
        return deriveFromRequest();
    }

    private String deriveFromRequest() {
        var attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servlet) {
            var request = servlet.getRequest();
            String session = "public";
            try {
                var current = request.getSession(false);
                if (current != null) {
                    session = "s-" + Integer.toHexString(current.getId().hashCode());
                }
            } catch (Exception ignored) {
                // No session available: treat as public.
            }
            var locale = request.getLocale();
            var language = locale != null ? locale.toLanguageTag() : "";
            return session + "|" + language;
        }
        return "";
    }
}
