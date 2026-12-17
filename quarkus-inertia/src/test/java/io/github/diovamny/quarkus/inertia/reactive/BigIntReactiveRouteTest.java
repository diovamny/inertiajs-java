package io.github.diovamny.quarkus.inertia.reactive;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

/**
 * BigInt on Quarkus Reactive routes (`@RouteBase`/`@Route` + `renderVertx`):
 * per-response opt-in / opt-out; global disabled; `BigInteger` beyond `2^53 - 1`.
 * Evidence is Reactive-specific; not reused from JAX-RS/REST.
 */
@QuarkusTest
class BigIntReactiveRouteTest {

    private static final String HUGE_MARKER = "\"id\":{\"$bigint\":\"9007199254740993\"}";
    private static final String HUGE_PLAIN = "\"id\":9007199254740993";

    private static String version() {
        return "9cd9897d9fe9f17bca67cda20cf63f6d3c383f0300b3b51f01fabdea6dbd05d7";
    }

    @Test
    void globalDisabledDefaultStaysPlainAndOmitsFlag() {
        given()
            .header("X-Inertia", "true").header("X-Inertia-Version", version())
            .when().get("/bigint-reactive/default")
            .then()
                .log().all()
                .statusCode(200)
                .body(containsString(HUGE_PLAIN))
                .body(not(containsString("$bigint")))
                .body(not(containsString("preserveBigIntegers")));
    }

    @Test
    void perResponseOptInMarksUnsafeBigIntegerAndStampsPageFlag() {
        given()
            .header("X-Inertia", "true").header("X-Inertia-Version", version())
            .when().get("/bigint-reactive/opt-in")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body(containsString(HUGE_MARKER))
                .body(containsString("\"preserveBigIntegers\":true"))
                .body(containsString("\"safe\":42"));
    }

    @Test
    void perResponseOptOutKeepsPlainWireAndOmitsFlag() {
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

    /**
     * A02.1: the JSON visit and the initial HTML document must both deliver
     * the exact digits across the JS-safe boundary, positive and negative,
     * in lists, nested maps and wide values.
     */
    @Test
    void boundariesCarryExactDigitsOnJsonVisitAndBootstrap() {
        given()
            .header("X-Inertia", "true").header("X-Inertia-Version", version())
            .when().get("/bigint-reactive/boundaries")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body(containsString("\"$bigint\":\"9007199254740992\""))
                .body(containsString("\"$bigint\":\"9007199254740993\""))
                .body(containsString("\"$bigint\":\"-9007199254740992\""))
                .body(containsString("\"$bigint\":\"-9007199254740993\""))
                // Safe integers stay plain numbers.
                .body(containsString("\"maxSafe\":9007199254740991"))
                .body(containsString("\"safe\":42"))
                .body(containsString("\"preserveBigIntegers\":true"))
                // No rounded plain form of the wrapped values leaks through.
                .body(not(containsString(":9007199254740992")))
                .body(not(containsString(":9007199254740993")));

        // The browser bootstrap embeds the same digits (A02.1, initial load).
        given()
            .when().get("/bigint-reactive/boundaries")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body(containsString("\"$bigint\":\"9007199254740992\""))
                .body(containsString("\"$bigint\":\"9007199254740993\""))
                .body(containsString("\"maxSafe\":9007199254740991"));
    }
}
