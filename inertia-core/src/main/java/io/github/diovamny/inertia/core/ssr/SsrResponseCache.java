package io.github.diovamny.inertia.core.ssr;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Bounded in-memory cache for SSR sidecar responses (Rails
 * {@code ssr_cache} parity).
 *
 * <p>The base key is the MD5 hex of the page JSON, so structurally identical
 * pages share one entry. The page JSON already carries asset {@code version},
 * {@code flash}, {@code props} (user-specific data, locale strings) and
 * {@code url}. A second, explicit {@code identityContext} dimension can be
 * supplied for state the sidecar sees through the request but that is not in
 * the JSON (for example a hashed session id or the request locale). It is
 * concatenated into the key, so two sessions with an otherwise identical page
 * never share an SSR fragment (A03.3). Callers that cannot isolate a
 * personalized response simply omit the cache call.</p>
 *
 * <p>Entries expire after their TTL; expired entries are dropped on access
 * and the cache evicts the oldest entries beyond {@code maxEntries}.
 * Thread-safe.</p>
 */
public class SsrResponseCache {

    /**
     * A cached SSR payload.
     *
     * @param body      the rendered app HTML fragment
     * @param head      the rendered head fragments
     * @param expiresAt epoch millis when the entry expires
     */
    public record Entry(String body, java.util.List<String> head, long expiresAt) {
    }

    private final int maxEntries;
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    /**
     * @param maxEntries upper bound of live entries (at least 1)
     */
    public SsrResponseCache(int maxEntries) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be at least 1");
        }
        this.maxEntries = maxEntries;
    }

    /**
     * Look up the SSR payload for a page JSON document.
     *
     * @param pageJson the page JSON
     * @return the live entry, or empty on miss/expiry
     */
    public Optional<Entry> get(String pageJson) {
        return get(pageJson, "");
    }

    /**
     * Look up the SSR payload for a page JSON document within an explicit
     * identity context (session/user/locale).
     *
     * @param pageJson        the page JSON
     * @param identityContext identity dimension, or {@code null}/{@code ""}
     *                        for a shared public entry
     * @return the live entry, or empty on miss/expiry
     */
    public synchronized Optional<Entry> get(String pageJson, String identityContext) {
        if (pageJson == null) {
            return Optional.empty();
        }
        var cacheKey = key(pageJson, identityContext);
        var entry = entries.get(cacheKey);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.expiresAt() <= System.currentTimeMillis()) {
            entries.remove(cacheKey);
            return Optional.empty();
        }
        return Optional.of(entry);
    }

    /**
     * Store the SSR payload for a page JSON document.
     *
     * @param pageJson the page JSON
     * @param body     the rendered app HTML fragment
     * @param head     the rendered head fragments
     * @param ttl      how long the entry stays live
     * @param ttlUnit  unit of the TTL
     */
    public void put(String pageJson, String body, java.util.List<String> head,
            long ttl, java.util.concurrent.TimeUnit ttlUnit) {
        put(pageJson, body, head, "", ttl, ttlUnit);
    }

    /**
     * Store the SSR payload for a page JSON document within an explicit
     * identity context (session/user/locale).
     *
     * @param pageJson        the page JSON
     * @param body            the rendered app HTML fragment
     * @param head            the rendered head fragments
     * @param identityContext identity dimension, or {@code null}/{@code ""}
     *                        for a shared public entry
     * @param ttl             how long the entry stays live
     * @param ttlUnit         unit of the TTL
     */
    public synchronized void put(String pageJson, String body, java.util.List<String> head,
            String identityContext, long ttl, java.util.concurrent.TimeUnit ttlUnit) {
        if (pageJson == null) {
            return;
        }
        entries.put(key(pageJson, identityContext), new Entry(body,
            head != null ? java.util.List.copyOf(head) : java.util.List.of(),
            System.currentTimeMillis() + Math.max(0, ttlUnit.toMillis(ttl))));
        while (entries.size() > maxEntries) {
            var oldest = entries.keySet().iterator().next();
            entries.remove(oldest);
        }
    }

    /**
     * Drop every entry.
     */
    public synchronized void invalidateAll() {
        entries.clear();
    }

    /**
     * Number of live entries (expired ones are purged first).
     */
    public synchronized int size() {
        entries.entrySet().removeIf(entry ->
            entry.getValue().expiresAt() <= System.currentTimeMillis());
        return entries.size();
    }

    /**
     * MD5 hex of the page JSON with no identity dimension (public entry).
     */
    public static String key(String pageJson) {
        return key(pageJson, "");
    }

    /**
     * MD5 hex of {@code pageJson} plus the identity context (A03.3). The
     * separator is a control character that cannot appear in compact JSON, so
     * no pair of (page, identity) tuples can collide by concatenation.
     *
     * @param pageJson        the page JSON
     * @param identityContext identity dimension; {@code null} means public
     * @return the 32-char MD5 hex key
     */
    public static String key(String pageJson, String identityContext) {
        var material = pageJson + "\u0000" + (identityContext == null ? "" : identityContext);
        try {
            var digest = MessageDigest.getInstance("MD5")
                .digest(material.getBytes(StandardCharsets.UTF_8));
            var hex = new StringBuilder(digest.length * 2);
            for (var b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("MD5 unavailable", e);
        }
    }
}
