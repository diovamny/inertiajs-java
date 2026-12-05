package io.github.diovamny.quarkus.inertia.protocol;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Per-response {@code clearHistory} with the global
 * {@code inertia.clear-history} flag disabled.
 */
@QuarkusTest
class HistoryFlagsQuarkusTest {

    @Test
    void defaultHistoryFlagsAreExplicitFalse() {
        given()
            .header("X-Inertia", "true")
            .when().get("/history-test")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("encryptHistory", equalTo(false))
                .body("clearHistory", equalTo(false))
                .body("preserveFragment", equalTo(false));
    }

    @Test
    void perRequestClearHistoryTrueOverridesDefault() {
        given()
            .header("X-Inertia", "true")
            .when().get("/history-test/clear-on")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("clearHistory", equalTo(true));
    }

    @Test
    void perRequestEncryptHistoryTrueOverridesDefault() {
        given()
            .header("X-Inertia", "true")
            .when().get("/history-test/encrypt-on")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("encryptHistory", equalTo(true));
    }
}
