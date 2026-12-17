package io.github.diovamny.quarkus.inertia.flash;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.quarkus.test.junit.QuarkusTest;

/**
 * A04.1 on Quarkus: {@code forgetFlashed} removes the named flash values,
 * keeps the others and never touches validation errors.
 */
@QuarkusTest
class ForgetFlashedQuarkusTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private HttpClient clientWithCookies() {
        return HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
            .build();
    }

    private String base() {
        return "http://localhost:" + io.restassured.RestAssured.port;
    }

    private String version() {
        return "9cd9897d9fe9f17bca67cda20cf63f6d3c383f0300b3b51f01fabdea6dbd05d7";
    }

    /** Seed the flash values through a first visit so the session holds them. */
    private void seedMessages(HttpClient client) throws Exception {
        client.send(HttpRequest.newBuilder(URI.create(base() + "/flash-forget/many"))
            .header("X-Inertia", "true")
            .header("X-Inertia-Version", version())
            .GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode flashOf(HttpClient client, String path) throws Exception {
        var response = client.send(HttpRequest.newBuilder(URI.create(base() + path))
            .header("X-Inertia", "true")
            .header("X-Inertia-Version", version())
            .GET().build(), HttpResponse.BodyHandlers.ofString());
        org.junit.jupiter.api.Assertions.assertEquals(200, response.statusCode());
        return JSON.readTree(response.body()).path("flash");
    }

    @Test
    void allMessagesAreDeliveredWhenNothingIsForgotten() throws Exception {
        var client = clientWithCookies();
        seedMessages(client);

        var flash = flashOf(client, "/flash-forget/all");
        org.junit.jupiter.api.Assertions.assertEquals("primero", flash.path("one").asText());
        org.junit.jupiter.api.Assertions.assertEquals("segundo", flash.path("two").asText());
        org.junit.jupiter.api.Assertions.assertEquals("tercero", flash.path("three").asText());
    }

    @Test
    void forgettingOneKeyKeepsTheOthers() throws Exception {
        var client = clientWithCookies();
        seedMessages(client);

        var flash = flashOf(client, "/flash-forget/forget?keys=one");
        org.junit.jupiter.api.Assertions.assertTrue(flash.path("one").isMissingNode());
        org.junit.jupiter.api.Assertions.assertEquals("segundo", flash.path("two").asText());
        org.junit.jupiter.api.Assertions.assertEquals("tercero", flash.path("three").asText());
    }

    @Test
    void forgettingSeveralKeysKeepsTheRemainingOne() throws Exception {
        var client = clientWithCookies();
        seedMessages(client);

        var flash = flashOf(client, "/flash-forget/forget?keys=one&keys=three");
        org.junit.jupiter.api.Assertions.assertTrue(flash.path("one").isMissingNode());
        org.junit.jupiter.api.Assertions.assertEquals("segundo", flash.path("two").asText());
        org.junit.jupiter.api.Assertions.assertTrue(flash.path("three").isMissingNode());
    }

    @Test
    void forgettingAnUnknownKeyKeepsEveryMessage() throws Exception {
        var client = clientWithCookies();
        seedMessages(client);

        var flash = flashOf(client, "/flash-forget/forget?keys=missing");
        org.junit.jupiter.api.Assertions.assertEquals("primero", flash.path("one").asText());
        org.junit.jupiter.api.Assertions.assertEquals("segundo", flash.path("two").asText());
        org.junit.jupiter.api.Assertions.assertEquals("tercero", flash.path("three").asText());
    }
}
