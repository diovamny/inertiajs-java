package io.github.diovamny.spring.inertia.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class JpaGuardrailConfigTest {

    private InertiaProperties propertiesWithMode(String mode) {
        var properties = new InertiaProperties();
        properties.getGuardrails().getJpa().setMode(mode);
        return properties;
    }

    @Test
    void acceptsSupportedModes() {
        for (var mode : new String[] { "warn", "error", "disabled", null, "" }) {
            assertThatNoException().isThrownBy(
                () -> new InertiaConfigValidator(propertiesWithMode(mode)));
        }
    }

    @Test
    void rejectsUnknownMode() {
        assertThatThrownBy(() -> new InertiaConfigValidator(propertiesWithMode("silent")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("inertia.guardrails.jpa.mode");
    }

    @Test
    void defaultsToWarn() {
        assertThat(new InertiaProperties().getGuardrails().getJpa().getMode()).isEqualTo("warn");
    }
}
