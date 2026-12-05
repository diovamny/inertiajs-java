package io.github.diovamny.quarkus.inertia.live;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class SocketIdQuarkusTest {

    @Test
    void socketIdIsExposedToThePageForBroadcastIntegrations() {
        given()
            .header("X-Inertia", "true")
            .header("X-Socket-Id", "socket-42")
            .when().get("/live-props/socket-id")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("props.socketId", equalTo("socket-42"));
    }
}
