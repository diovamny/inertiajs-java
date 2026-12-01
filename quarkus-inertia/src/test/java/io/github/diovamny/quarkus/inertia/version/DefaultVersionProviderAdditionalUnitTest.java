package io.github.diovamny.quarkus.inertia.version;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import io.github.diovamny.quarkus.inertia.config.InertiaConfig;

/** Pure unit coverage for every version strategy of the default provider. */
class DefaultVersionProviderAdditionalUnitTest {

    private DefaultVersionProvider provider(String strategy, String custom) {
        var config = mock(InertiaConfig.class);
        when(config.versionStrategy()).thenReturn(strategy);
        when(config.versionCustom()).thenReturn(Optional.ofNullable(custom));
        return new DefaultVersionProvider(config);
    }

    @Test
    void customVersionWins() {
        assertThat(provider("auto", "my-version").getVersion()).isEqualTo("my-version");
    }

    @Test
    void viteManifestStrategyFallsBackWhenManifestIsAbsent() {
        var version = provider("vite-manifest", null).getVersion();
        assertThat(version).isNotBlank();
    }

    @Test
    void sha256StrategyFingerprintsWebAssets() {
        assertThat(provider("sha256", null).getVersion()).isNotBlank();
    }

    @Test
    void autoStrategyFingerprintsWebAssets() {
        assertThat(provider("auto", null).getVersion()).isNotBlank();
    }

    @Test
    void unknownStrategyUsesStableFallback() {
        assertThat(provider("legacy", null).getVersion()).isNotBlank();
    }

    @Test
    void runtimeOverrideIsIgnoredWithoutVertxContext() {
        var p = provider("auto", "v1");
        p.setVersion("v2");
        assertThat(p.getVersion()).isEqualTo("v1");
    }
}

