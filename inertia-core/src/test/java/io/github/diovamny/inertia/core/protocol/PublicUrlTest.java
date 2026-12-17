package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** H06: absolute public conflict URL (origin + prefix + path + query). */
class PublicUrlTest {

    @Test
    void buildsAbsoluteUrlFromRequestOrigin() {
        assertThat(PublicUrl.conflict(null, "http", "localhost:8080", "/orders?page=2&q=a%20b"))
            .isEqualTo("http://localhost:8080/orders?page=2&q=a%20b");
    }

    @Test
    void configuredOriginWinsOverRequest() {
        assertThat(PublicUrl.conflict("https://app.example.com/", "http", "localhost:8080",
            "/orders?page=2"))
            .isEqualTo("https://app.example.com/orders?page=2");
    }

    @Test
    void preservesDeploymentPrefixAndRepeatedParameters() {
        assertThat(PublicUrl.conflict(null, "https", "app.example.com",
            "/app/orders?a=1&a=2"))
            .isEqualTo("https://app.example.com/app/orders?a=1&a=2");
    }

    @Test
    void noRequestUrlFallsBackToOriginRoot() {
        assertThat(PublicUrl.conflict(null, "http", "localhost:8080", null))
            .isEqualTo("http://localhost:8080/");
    }

    @Test
    void alreadyAbsoluteRequestUrlIsPreserved() {
        assertThat(PublicUrl.conflict(null, "http", "localhost:8080",
            "https://other.example.com/x"))
            .isEqualTo("https://other.example.com/x");
    }

    @Test
    void missingAuthorityKeepsSchemeOnly() {
        assertThat(PublicUrl.conflict(null, "http", null, "/orders"))
            .isEqualTo("http:///orders");
    }
}
