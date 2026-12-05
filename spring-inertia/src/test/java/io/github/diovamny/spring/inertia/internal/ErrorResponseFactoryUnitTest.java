package io.github.diovamny.spring.inertia.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import io.github.diovamny.spring.inertia.config.InertiaProperties;

/** PIT-visible coverage for the default error-details policy. */
class ErrorResponseFactoryUnitTest {

    @Test
    void errorDetailsAreHiddenByDefault() {
        var factory = new ErrorResponseFactory(
            new JacksonJsonProvider(new tools.jackson.databind.ObjectMapper()),
            new InertiaProperties());

        var body = factory.createErrorPage(new RuntimeException("boom"));

        assertThat(body).contains("Internal Server Error");
        assertThat(body).doesNotContain("boom");
    }
}
