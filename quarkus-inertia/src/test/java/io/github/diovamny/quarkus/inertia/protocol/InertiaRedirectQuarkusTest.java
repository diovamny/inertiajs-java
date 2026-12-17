package io.github.diovamny.quarkus.inertia.protocol;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class InertiaRedirectQuarkusTest {

    @Test
    void backWithFlashesSuccessAfterRedirect() {
        var session = given()
            .when().get("/back-redirect-test")
            .then().statusCode(200).extract();
        var cookies = session.cookies();
        var token = session.cookie("XSRF-TOKEN");

        given()
            .cookies(cookies)
            .header("X-XSRF-TOKEN", token)
            .header("X-Inertia", "true")
            .header("Referer", "/back-redirect-test")
            .redirects().follow(false)
            .when().post("/back-redirect-test/flash")
            .then()
                .log().ifValidationFails()
                .statusCode(303)
                .header("Vary", containsString("X-Inertia"))
                .header("Location", endsWith("/back-redirect-test"));

        given()
            .cookies(cookies)
            .header("X-Inertia", "true")
            .when().get("/back-redirect-test")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("flash.success", equalTo("Registro actualizado correctamente."))
                // H03: messages live only in page.flash (no legacy flat copy).
                .body("props.success", org.hamcrest.Matchers.nullValue());
    }

    @Test
    void backWithErrorsLandsInPropsErrorsAfterRedirect() {
        var session = given()
            .when().get("/back-redirect-test")
            .then().statusCode(200).extract();
        var cookies = session.cookies();
        var token = session.cookie("XSRF-TOKEN");

        given()
            .cookies(cookies)
            .header("X-XSRF-TOKEN", token)
            .header("X-Inertia", "true")
            .header("Referer", "/back-redirect-test")
            .redirects().follow(false)
            .when().post("/back-redirect-test/errors")
            .then()
                .log().ifValidationFails()
                .statusCode(303)
                .header("Location", endsWith("/back-redirect-test"));

        given()
            .cookies(cookies)
            .header("X-Inertia", "true")
            .when().get("/back-redirect-test")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("props.errors.email", equalTo("El correo electrónico no es válido."))
                .body("$", not(hasKey("flash")));
    }

    @Test
    void chainedWithAndWithErrorsLandsBothInProps() {
        var session = given()
            .when().get("/back-redirect-test")
            .then().statusCode(200).extract();
        var cookies = session.cookies();
        var token = session.cookie("XSRF-TOKEN");

        given()
            .cookies(cookies)
            .header("X-XSRF-TOKEN", token)
            .header("X-Inertia", "true")
            .header("Referer", "/back-redirect-test")
            .redirects().follow(false)
            .when().post("/back-redirect-test/chain")
            .then()
                .log().ifValidationFails()
                .statusCode(303);

        given()
            .cookies(cookies)
            .header("X-Inertia", "true")
            .when().get("/back-redirect-test")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("flash.success", equalTo("ok"))
                .body("flash", not(hasKey("errors")))
                .body("props.errors.email", equalTo("invalid"));
    }

    @Test
    void flashSurvivesVersionMismatchThenDocumentLoad() {
        var session = given()
            .when().get("/back-redirect-test")
            .then().statusCode(200).extract();
        var cookies = session.cookies();
        var token = session.cookie("XSRF-TOKEN");

        given()
            .cookies(cookies)
            .header("X-XSRF-TOKEN", token)
            .header("X-Inertia", "true")
            .redirects().follow(false)
            .when().post("/back-redirect-test/flash")
            .then()
                .statusCode(303);

        // Stale client version: 409 without consuming the flash.
        given()
            .cookies(cookies)
            .header("X-Inertia", "true")
            .header("X-Inertia-Version", "stale")
            .when().get("/back-redirect-test")
            .then()
                .log().ifValidationFails()
                .statusCode(409)
                .header("X-Inertia-Location", endsWith("/back-redirect-test"));

        // Document reload with a valid version delivers the flash once.
        given()
            .cookies(cookies)
            .header("X-Inertia", "true")
            .when().get("/back-redirect-test")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("flash.success", equalTo("Registro actualizado correctamente."));

        given()
            .cookies(cookies)
            .header("X-Inertia", "true")
            .when().get("/back-redirect-test")
            .then()
                .statusCode(200)
                .body("$", not(hasKey("flash")));
    }

    @Test
    void redirectWithFlashLandsInPropsAfterRedirect() {
        var session = given()
            .when().get("/back-redirect-test")
            .then().statusCode(200).extract();
        var cookies = session.cookies();
        var token = session.cookie("XSRF-TOKEN");

        given()
            .cookies(cookies)
            .header("X-XSRF-TOKEN", token)
            .header("X-Inertia", "true")
            .redirects().follow(false)
            .when().post("/back-redirect-test/redirect-flash")
            .then()
                .log().ifValidationFails()
                .statusCode(303)
                .header("Location", endsWith("/back-redirect-test"));

        given()
            .cookies(cookies)
            .header("X-Inertia", "true")
            .when().get("/back-redirect-test")
            .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("flash.success", equalTo("Contact created."))
                .body("props.success", org.hamcrest.Matchers.nullValue());
    }
}
