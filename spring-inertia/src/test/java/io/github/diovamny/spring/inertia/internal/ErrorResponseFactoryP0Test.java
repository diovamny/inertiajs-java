package io.github.diovamny.spring.inertia.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import io.github.diovamny.inertia.core.spi.JsonProvider;
import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.spring.inertia.protocol.InertiaHeaderExtractor;
import io.github.diovamny.spring.inertia.spi.ErrorMapper;
import io.github.diovamny.spring.inertia.version.VersionProvider;

/** P0-4: error responses are shaped by request type and use the server version. */
class ErrorResponseFactoryP0Test {

    private final JsonProvider jsonProvider = new JacksonJsonProvider(new tools.jackson.databind.ObjectMapper());
    private final InertiaProperties properties = new InertiaProperties();

    @AfterEach
    void clearContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    private void bind(MockHttpServletRequest request) {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @Test
    void inertiaErrorHasInertiaJsonShape() {
        var request = new MockHttpServletRequest("GET", "/boom");
        request.addHeader("X-Inertia", "true");
        bind(request);

        var response = new ErrorResponseFactory(jsonProvider, properties).map(new RuntimeException("boom"));

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getHeaders().getFirst("X-Inertia")).isEqualTo("true");
        assertThat(response.getHeaders().getFirst("Vary")).contains("X-Inertia");
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
    }

    @Test
    void plainRequestDoesNotGetInertiaHeadersOrJsonContentType() {
        var request = new MockHttpServletRequest("GET", "/boom");
        bind(request);

        var response = new ErrorResponseFactory(jsonProvider, properties).map(new RuntimeException("boom"));

        assertThat(response.getHeaders().getFirst("X-Inertia")).isNull();
        assertThat(response.getHeaders().getFirst("Vary")).isNull();
        assertThat(response.getHeaders().getContentType()).isNull();
    }

    @Test
    void classifiesBeforeTheInterceptorFromTheHttpRequest() {
        var request = new MockHttpServletRequest("GET", "/boom");
        request.addHeader("X-Inertia", "true");
        bind(request);

        assertThat(new ErrorResponseFactory(jsonProvider, properties).isErrorResponseExpected()).isTrue();
    }

    @Test
    void serverVersionComesFromTheProviderNeverFromTheClientHeader() {
        var request = new MockHttpServletRequest("GET", "/boom");
        request.addHeader("X-Inertia", "true");
        request.addHeader("X-Inertia-Version", "client-supplied");
        bind(request);

        VersionProvider versionProvider = () -> "server-v9";
        var body = new ErrorResponseFactory(jsonProvider, properties, versionProvider)
            .createErrorPage(HttpStatus.INTERNAL_SERVER_ERROR.value(), "Internal Server Error");

        assertThat(body).contains("\"version\":\"server-v9\"");
        assertThat(body).doesNotContain("client-supplied");
    }

    @Test
    void pageVersionOverridesTheProvider() {
        var request = new MockHttpServletRequest("GET", "/boom");
        request.addHeader("X-Inertia", "true");
        request.setAttribute(
            io.github.diovamny.spring.inertia.protocol.PageObjectBuilder.CONTEXT_PAGE_VERSION, "page-v1");
        bind(request);

        VersionProvider versionProvider = () -> "server-v9";
        var body = new ErrorResponseFactory(jsonProvider, properties, versionProvider)
            .createErrorPage(HttpStatus.INTERNAL_SERVER_ERROR.value(), "Internal Server Error");

        assertThat(body).contains("\"version\":\"page-v1\"");
    }

    @Test
    void customErrorMapperWins() {
        var request = new MockHttpServletRequest("GET", "/boom");
        request.addHeader("X-Inertia", "true");
        ErrorMapper mapper = ex -> org.springframework.http.ResponseEntity.status(418).body("mapped");
        request.setAttribute(ErrorResponseFactory.CONTEXT_KEY, mapper);
        bind(request);

        var response = new ErrorResponseFactory(jsonProvider, properties).map(new RuntimeException("boom"));

        assertThat(response.getStatusCode().value()).isEqualTo(418);
        assertThat(response.getBody()).isEqualTo("mapped");
    }

    @Test
    void notFoundHasInertiaShapeForInertiaVisits() {
        var request = new MockHttpServletRequest("GET", "/missing");
        request.addHeader("X-Inertia", "true");
        bind(request);

        var response = new ErrorResponseFactory(jsonProvider, properties)
            .notFound(new org.springframework.web.servlet.resource.NoResourceFoundException(
                org.springframework.http.HttpMethod.GET, "/missing", "missing"));

        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertThat(response.getHeaders().getFirst("X-Inertia")).isEqualTo("true");
        assertThat(response.getHeaders().getFirst("Vary")).contains("X-Inertia");
    }
}
