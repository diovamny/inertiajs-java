package io.github.diovamny.quarkus.inertia.protocol;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;

import java.util.Map;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

/**
 * Global {@code inertia.clear-history=true}: pages opt out per response via
 * {@code inertia.clearHistory(false)}.
 */
@QuarkusTest
@TestProfile(ClearHistoryGlobalQuarkusTest.GlobalOnProfile.class)
class ClearHistoryGlobalQuarkusTest {

    public static class GlobalOnProfile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("inertia.clear-history", "true");
        }
    }

    @Test
    void globalClearHistoryTrueApplies() {
        given()
            .header("X-Inertia", "true")
            .when().get("/history-test")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("clearHistory", equalTo(true));
    }

    @Test
    void perRequestFalseOverridesGlobalTrue() {
        given()
            .header("X-Inertia", "true")
            .when().get("/history-test/clear-off")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                // P1-3: per-request `false` overrides global `true`; flag omitted when false.
                .body("$", not(hasKey("clearHistory")));
    }
}
