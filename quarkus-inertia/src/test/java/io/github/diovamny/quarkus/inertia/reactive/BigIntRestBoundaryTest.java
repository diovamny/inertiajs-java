package io.github.diovamny.quarkus.inertia.reactive;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

/**
 * A02.1 on the Quarkus REST (JAX-RS) path: exact digits of every integer
 * across the JS-safe boundary, positive and negative, in lists, nested maps
 * and wide {@code BigInteger} values.
 */
@QuarkusTest
class BigIntRestBoundaryTest {

    private static String version() {
        return "9cd9897d9fe9f17bca67cda20cf63f6d3c383f0300b3b51f01fabdea6dbd05d7";
    }

    @Test
    void restBoundariesCarryExactDigitsOnJsonVisitAndBootstrap() {
        given()
            .header("X-Inertia", "true").header("X-Inertia-Version", version())
            .when().get("/bigint-rest/boundaries")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body(containsString("\"$bigint\":\"9007199254740992\""))
                .body(containsString("\"$bigint\":\"9007199254740993\""))
                .body(containsString("\"$bigint\":\"-9007199254740992\""))
                .body(containsString("\"$bigint\":\"-9007199254740993\""))
                .body(containsString("\"preserveBigIntegers\":true"))
                // Safe integers stay plain numbers.
                .body(containsString("\"maxSafe\":9007199254740991"))
                .body(containsString("\"safe\":42"))
                .body(containsString("\"label\":\"x\""))
                // No rounded plain form of the wrapped values leaks through.
                .body(not(containsString(":9007199254740992")))
                .body(not(containsString(":9007199254740993")))
                .body(not(containsString(":-9007199254740993")));

        // The browser bootstrap embeds the same digits (initial load).
        given()
            .when().get("/bigint-rest/boundaries")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body(containsString("\"$bigint\":\"9007199254740992\""))
                .body(containsString("\"$bigint\":\"9007199254740993\""))
                .body(containsString("\"maxSafe\":9007199254740991"));
    }
}
