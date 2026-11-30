package io.github.diovamny.quarkus.inertia.guardrail;

import static io.restassured.RestAssured.given;

import java.util.Map;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

/**
 * The guardrail runs in finish(), after suppliers and live props have produced
 * their real values, so entities created lazily cannot bypass it.
 */
@QuarkusTest
@TestProfile(JpaGuardrailTimingQuarkusTest.ErrorProfile.class)
class JpaGuardrailTimingQuarkusTest {

    public static class ErrorProfile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("inertia.guardrails.jpa.mode", "error");
        }
    }

    @Test
    void detectsEntityFromDeferredResolver() {
        given()
            .header("X-Inertia", "true")
            .header("X-Inertia-Partial-Component", "JpaGuardPage")
            .header("X-Inertia-Partial-Data", "entity")
            .when().get("/jpa-guardrail-test/deferred")
            .then()
                .statusCode(500);
    }

    @Test
    void detectsEntityFromLiveProp() {
        given()
            .header("X-Inertia", "true")
            .when().get("/jpa-guardrail-test/live")
            .then()
                .statusCode(500);
    }
}
