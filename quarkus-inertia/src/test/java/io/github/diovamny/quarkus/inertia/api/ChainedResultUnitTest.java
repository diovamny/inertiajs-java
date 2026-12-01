package io.github.diovamny.quarkus.inertia.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.quarkus.inertia.renderer.SsrCachePolicy;
import io.smallrye.mutiny.Uni;

/** Pure unit coverage for the chainable render/redirect result wrappers. */
class ChainedResultUnitTest {

    @Test
    void renderChainsFlashWithAndErrors() {
        var flashStore = mock(FlashStore.class);
        var ssr = mock(SsrCachePolicy.class);
        var render = new InertiaRender(Uni.createFrom().item((Object) "ok"), flashStore, ssr);

        assertThat(render.flash("k", "v")).isSameAs(render);
        assertThat(render.flash(Map.of("k2", "v2"))).isSameAs(render);
        assertThat(render.with("a", 1)).isSameAs(render);
        assertThat(render.with(Map.of("b", 2))).isSameAs(render);
        assertThat(render.withErrors(Map.of("email", "bad"))).isSameAs(render);
        assertThat(render.withErrorMessages(Map.of("name", java.util.List.of("required"))))
            .isSameAs(render);
        assertThat(render.enableSsrCache(Duration.ofSeconds(5))).isSameAs(render);
        assertThat(render.await().indefinitely()).isEqualTo("ok");
        assertThat(render.toMulti()).isNotNull();
        assertThat(render.convert()).isNotNull();
        verify(flashStore).put("k", "v");
    }

    @Test
    void redirectChainsFlashWithAndErrors() {
        var flashStore = mock(FlashStore.class);
        var redirect = new InertiaRedirect(Uni.createFrom().item((Object) "ok"), flashStore);

        assertThat(redirect.with("a", 1)).isSameAs(redirect);
        assertThat(redirect.with(Map.of("b", 2))).isSameAs(redirect);
        assertThat(redirect.flash("k", "v")).isSameAs(redirect);
        assertThat(redirect.flash(Map.of("k2", "v2"))).isSameAs(redirect);
        assertThat(redirect.withFlash("k3", "v3")).isSameAs(redirect);
        assertThat(redirect.withFlash(Map.of("k4", "v4"))).isSameAs(redirect);
        assertThat(redirect.withErrors(Map.of("email", "bad"))).isSameAs(redirect);
        assertThat(redirect.withErrorMessages(Map.of("name", java.util.List.of("required"))))
            .isSameAs(redirect);
        assertThat(redirect.withInput(Map.of("name", "Joe"))).isSameAs(redirect);
        assertThat(redirect.await().indefinitely()).isEqualTo("ok");
    }
}
