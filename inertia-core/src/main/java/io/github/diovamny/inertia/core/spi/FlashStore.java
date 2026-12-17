package io.github.diovamny.inertia.core.spi;

import java.util.Map;

/**
 * Storage backend for flash data: values that live only for the next
 * request (typically written by {@code InertiaRedirect.with(...)} /
 * {@code inertia.flash(...)} and drained into the page props when the next
 * page is rendered).
 *
 * <p>Each adapter ships a session-backed default; register an implementation
 * with the adapter to provide a different backend.</p>
 */
public interface FlashStore {

    /**
     * Store a value under the given key, replacing any existing one.
     *
     * @param key   the key
     * @param value the value; must not be {@code null}
     */
    void put(String key, Object value);

    /**
     * Store all values of the given map, replacing existing entries.
     *
     * @param values the entries; must not be {@code null}
     */
    void putAll(Map<String, Object> values);

    /**
     * Read a value without removing it.
     *
     * @param key          the key
     * @param defaultValue returned when no value is stored
     * @return the stored value or the default
     */
    Object get(String key, Object defaultValue);

    /**
     * Read and remove a value.
     *
     * @param key          the key
     * @param defaultValue returned when no value is stored
     * @return the stored value or the default
     */
    Object pull(String key, Object defaultValue);

    /**
     * Read and remove all stored values.
     *
     * @return all remaining values; never {@code null}
     */
    Map<String, Object> drain();

    /**
     * Whether the store currently holds any value.
     *
     * @return {@code true} when at least one value is stored
     */
    boolean hasData();

    /**
     * Read all stored values without consuming them. Implementations backed
     * by a session should override this to return a copy of the session map.
     *
     * @return all stored values; never {@code null}
     */
    default Map<String, Object> peek() {
        return Map.of();
    }

    /**
     * Restore a snapshot taken before a bodyless response (304 or an
     * empty-200 conversion) without overwriting values written afterwards.
     * The default implementation merges {@code snapshot} into the current
     * values, giving precedence to values already present.
     *
     * @param snapshot values captured when the page was built
     */
    default void restore(Map<String, Object> snapshot) {
        var merged = io.github.diovamny.inertia.core.protocol.FlashPolicy.restoreMerge(peek(), snapshot);
        if (!merged.isEmpty()) {
            drain();
            putAll(merged);
        }
    }

    /**
     * Remove one or more flash values without touching the others and
     * without touching validation errors stored outside this store.
     *
     * @param keys the keys to forget
     */
    default void forget(String... keys) {
        if (keys == null || keys.length == 0) {
            return;
        }
        var remaining = new java.util.LinkedHashMap<>(peek());
        for (var key : keys) {
            remaining.remove(key);
        }
        drain();
        putAll(remaining);
    }
}
