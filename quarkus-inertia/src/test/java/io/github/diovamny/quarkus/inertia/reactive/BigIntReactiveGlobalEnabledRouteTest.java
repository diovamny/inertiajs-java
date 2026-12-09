package io.github.diovamny.quarkus.inertia.reactive;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

/** Global `inertia.bigint-enabled=true`; per-response `preserveBigIntegers(false)` wins; per-response `true` stays on. */
@QuarkusTest
@TestProfile(BigIntReactiveGlobalEnabledRouteTest.GlobalOnProfile.class)
class BigIntReactiveGlobalEnabledRouteTest {

    public static class GlobalOnProfile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("inertia.bigint-enabled", "true");
        }
    }

    private static final String HUGE_MARKER = "\"id\":{\"$bigint\":\"9007199254740993\"}";
    private static final String HUGE_PLAIN = "\"id\":9007199254740993";

    private static String version() {
        return "9cd9897d9fe9f17bca67cda20cf63f6d3c383f0300b3b51f01fabdea6dbd05d7";
    }

    @Test
    void globalEnabledDefaultEmitsMarkersAndFlag() {
        given()
            .header("X-Inertia", "true").header("X-Inertia-Version", version())
            .when().get("/bigint-reactive/default")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body(containsString(HUGE_MARKER))
                .body(containsString("\"preserveBigIntegers\":true"));
    }

    @Test
    void perResponseOptOutOverridesGlobalOn() {
        given()
            .header("X-Inertia", "true").header("X-Inertia-Version", version())
            .when().get("/bigint-reactive/opt-out")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body(containsString(HUGE_PLAIN))
                .body(not(containsString("$bigint")))
                .body(not(containsString("preserveBigIntegers")));
    }

    @Test
    void perResponseOptInKeepsGlobalOn() {
        given()
            .header("X-Inertia", "true").header("X-Inertia-Version", version())
            .when().get("/bigint-reactive/opt-in")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body(containsString(HUGE_MARKER))
                .body(containsString("\"preserveBigIntegers\":true"));
    }
}
