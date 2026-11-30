package io.github.diovamny.quarkus.inertia.csrf;

import static io.restassured.RestAssured.given;

import java.util.Map;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

/** Opt-in legacy posture: reject non-Inertia state-changing requests with 419. */
@QuarkusTest
@TestProfile(CsrfReject419QuarkusTest.RejectProfile.class)
class CsrfReject419QuarkusTest {

    public static class RejectProfile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("inertia.security.non-inertia-csrf-action", "reject-419");
        }
    }

    @Test
    void nonInertiaPostIsRejectedWhenOptedIn() {
        given()
            .when().post("/csrf-test")
            .then()
                .statusCode(419);
    }

    @Test
    void inertiaPostStillUsesThe303Contract() {
        given()
            .redirects().follow(false)
            .header("X-Inertia", "true")
            .when().post("/csrf-test")
            .then()
                .statusCode(303);
    }
}
