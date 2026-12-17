package io.github.diovamny.inertia.core.spi;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * A04.1: the {@link FlashStore#forget(String...)} default must remove only the
 * named keys, leave the rest intact and be a no-op for unknown or empty
 * arguments. Validation errors never live in this store (they are projected
 * into {@code page.props.errors}), so nothing here can drop them.
 */
class FlashStoreForgetTest {

    private final Map<String, Object> backing = new LinkedHashMap<>();

    /** Minimal in-memory store exercising only the SPI defaults. */
    private final FlashStore store = new FlashStore() {
        @Override public void put(String key, Object value) { backing.put(key, value); }
        @Override public void putAll(Map<String, Object> values) { backing.putAll(values); }
        @Override public Object get(String key, Object defaultValue) {
            return backing.getOrDefault(key, defaultValue);
        }
        @Override public Object pull(String key, Object defaultValue) {
            var value = backing.remove(key);
            return value != null ? value : defaultValue;
        }
        @Override public Map<String, Object> drain() { var copy = Map.copyOf(backing); backing.clear(); return copy; }
        @Override public boolean hasData() { return !backing.isEmpty(); }
        @Override public Map<String, Object> peek() { return Map.copyOf(backing); }
    };

    @Test
    void forgettingOneKeyKeepsTheOthers() {
        store.put("one", "primero");
        store.put("two", "segundo");
        store.put("three", "tercero");

        store.forget("one");

        assertThat(store.peek()).containsOnlyKeys("two", "three");
        assertThat(store.get("two", null)).isEqualTo("segundo");
    }

    @Test
    void forgettingSeveralKeysAtOnceKeepsTheRemainingOne() {
        store.putAll(Map.of("one", "a", "two", "b", "three", "c"));

        store.forget("one", "three");

        assertThat(store.peek()).containsOnlyKeys("two");
    }

    @Test
    void forgettingAnUnknownKeyIsANoOp() {
        store.put("one", "primero");

        store.forget("missing");

        assertThat(store.peek()).containsOnlyKeys("one");
    }

    @Test
    void forgettingNothingChangesNothing() {
        store.put("one", "primero");

        store.forget();
        store.forget((String[]) null);

        assertThat(store.peek()).containsOnlyKeys("one");
    }

    @Test
    void forgottenKeysAreGoneBeforeTheNextPageDrains() {
        store.put("one", "primero");
        store.put("two", "segundo");

        store.forget("one");
        var drained = store.drain();

        assertThat(drained).containsOnlyKeys("two");
        assertThat(store.hasData()).isFalse();
    }
}
