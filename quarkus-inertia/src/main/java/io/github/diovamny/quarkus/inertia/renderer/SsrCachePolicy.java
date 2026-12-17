package io.github.diovamny.quarkus.inertia.renderer;

import jakarta.enterprise.context.RequestScoped;

import io.github.diovamny.quarkus.inertia.protocol.InertiaContextLocals;

/**
 * Per-request SSR cache override, set via
 * {@code inertia.render(...).enableSsrCache(ttl)}. When absent the global
 * {@code inertia.ssr-cache-*} settings apply.
 *
 * <p>Besides the TTL, the policy carries the SSR cache <em>identity context</em>
 * (A03.3): it is folded into the cache key together with the page JSON so that
 * two sessions, locales or users never share a personalized SSR fragment.
 * Public pages use {@code ""} and still share one entry. The context is
 * derived from the current Vert.x request (a hashed session id plus the
 * accepted language) when it is not set explicitly; the raw session id is
 * never part of the key. Setting it to {@link #NO_CACHE} omits caching for a
 * response that cannot be isolated.</p>
 */
@RequestScoped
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
     * Explicitly set the identity context (hash of session/user id, locale, or
     * any dimension the sidecar can see but that is not in the page JSON).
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
        var ctx = io.vertx.core.Vertx.currentContext();
        if (ctx == null) {
            return "";
        }
        var rc = InertiaContextLocals.routingContext(ctx);
        if (rc == null) {
            return "";
        }
        var session = "public";
        try {
            var current = rc.session();
            if (current != null && current.id() != null) {
                session = "s-" + Integer.toHexString(current.id().hashCode());
            }
        } catch (Exception ignored) {
            // No session available: treat as public.
        }
        var accepted = rc.request().getHeader("Accept-Language");
        var language = accepted != null && !accepted.isBlank()
            ? accepted.split(",")[0].trim()
            : "";
        return session + "|" + language;
    }
}
