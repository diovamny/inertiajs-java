package io.github.diovamny.quarkus.inertia.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

/** Verifies SmallRye binding of {@code inertia.guardrails.jpa.mode}. */
@QuarkusTest
@TestProfile(JpaGuardrailConfigQuarkusTest.ErrorProfile.class)
class JpaGuardrailConfigQuarkusTest {

    public static class ErrorProfile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("inertia.guardrails.jpa.mode", "error");
        }
    }

    @Inject
    InertiaConfig config;

    @Test
    void bindsConfiguredMode() {
        assertEquals("error", config.jpaGuardrailMode());
    }
}
