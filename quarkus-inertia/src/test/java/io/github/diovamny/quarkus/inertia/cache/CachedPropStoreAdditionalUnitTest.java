package io.github.diovamny.quarkus.inertia.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import io.smallrye.mutiny.Uni;

class CachedPropStoreAdditionalUnitTest {

    @Test
    void cachesResolvedValueAndTracksStatistics() {
        var store = new CachedPropStore();
        var calls = new AtomicInteger();
        java.util.function.Supplier<Uni<Object>> resolver = () -> Uni.createFrom()
            .item((Object) ("value-" + calls.incrementAndGet()));

        assertThat(store.compute("k", Duration.ofMinutes(1), resolver).await().indefinitely())
            .isEqualTo("value-1");
        assertThat(store.compute("k", Duration.ofMinutes(1), resolver).await().indefinitely())
            .isEqualTo("value-1");
        assertThat(calls.get()).isEqualTo(1);
        assertThat(store.contains("k")).isTrue();
        assertThat(store.size()).isEqualTo(1);
        assertThat(store.getHits()).isEqualTo(1);
        assertThat(store.getMisses()).isEqualTo(1);
        assertThat(store.getHitRate()).isEqualTo(50.0);
    }

    @Test
    void expiredEntryIsRecomputed() {
        var store = new CachedPropStore();
        store.compute("k", Duration.ZERO, () -> Uni.createFrom().item((Object) "old")).await().indefinitely();
        assertThat(store.contains("k")).isFalse();
        assertThat(store.compute("k", Duration.ofMinutes(1), () -> Uni.createFrom().item((Object) "new"))
            .await().indefinitely()).isEqualTo("new");
    }

    @Test
    void defaultTtlAndEvictionAreConfigurable() {
        var store = new CachedPropStore();
        store.setDefaultTtl(Duration.ofMinutes(1));
        store.setMaxSize(1);
        store.compute("a", null, () -> Uni.createFrom().item((Object) 1)).await().indefinitely();
        store.compute("b", null, () -> Uni.createFrom().item((Object) 2)).await().indefinitely();
        assertThat(store.size()).isEqualTo(1);
        assertThat(store.getEvictions()).isGreaterThanOrEqualTo(1);
        store.evict("b");
        assertThat(store.size()).isZero();
        store.flush();
        assertThat(store.getHits()).isZero();
        assertThat(store.getMisses()).isZero();
        assertThat(store.getEvictions()).isZero();
        assertThat(store.getHitRate()).isZero();
    }

    @Test
    void resolverFailureIsPropagated() {
        var store = new CachedPropStore();
        var resolver = mock(java.util.function.Supplier.class);
        when(resolver.get()).thenThrow(new IllegalStateException("boom"));
        org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> store.compute("k", null, resolver).await().indefinitely())
            .isInstanceOf(IllegalStateException.class);
    }
}

