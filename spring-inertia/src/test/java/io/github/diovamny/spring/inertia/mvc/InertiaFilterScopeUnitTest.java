package io.github.diovamny.spring.inertia.mvc;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.spring.inertia.config.InertiaProperties;
import static org.mockito.Mockito.mock;

/** H01: response transformations must be limited to Inertia visits. */
class InertiaFilterScopeUnitTest {

    private final InertiaFilter filter = new InertiaFilter(new InertiaProperties(), mock(FlashStore.class));

    @AfterEach
    void clearContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void conventionalEmptyPostKeeps200WithoutLocationOrVary() throws Exception {
        var request = new MockHttpServletRequest("POST", "/api/thing");
        var response = run(request, 200, null, null);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Location")).isNull();
        assertThat(response.getContentAsString()).isEmpty();
        assertThat(response.getHeader("Vary")).isNull();
    }

    @Test
    void headAndOptionsEmpty200PassThroughEvenOnInertiaVisits() throws Exception {
        for (var method : new String[]{"HEAD", "OPTIONS"}) {
            var request = new MockHttpServletRequest(method, "/api/thing");
            request.addHeader("X-Inertia", "true");
            var response = run(request, 200, null, null);

            assertThat(response.getStatus()).as(method + " keeps its status").isEqualTo(200);
            assertThat(response.getHeader("Location")).isNull();
        }
    }

    @Test
    void conventionalRedirectIsNotNormalized() throws Exception {
        var request = new MockHttpServletRequest("PUT", "/api/thing");
        var response = run(request, 302, "/target", null);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location")).isEqualTo("/target");
    }

    @Test
    void inertiaStateChangingRedirectBecomesSeeOther() throws Exception {
        var request = new MockHttpServletRequest("PUT", "/thing");
        request.addHeader("X-Inertia", "true");
        var response = run(request, 302, "/target", null);

        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("/target");
    }

    @Test
    void fragmentRedirectOnInertiaVisitIsConflictRedirect() throws Exception {
        var request = new MockHttpServletRequest("GET", "/thing");
        request.addHeader("X-Inertia", "true");
        var response = run(request, 302, "/page#section", null);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Inertia-Redirect")).isEqualTo("/page#section");
        assertThat(response.getHeader("Location")).isNull();
    }

    @Test
    void prefetchFragmentRedirectKeepsOrdinaryRedirect() throws Exception {
        var request = new MockHttpServletRequest("GET", "/thing");
        request.addHeader("X-Inertia", "true");
        request.addHeader("Purpose", "prefetch");
        // The header extractor normally sets this attribute inside the chain.
        request.setAttribute("inertia-prefetch", "true");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        var response = run(request, 302, "/page#section", null);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getHeader("Location")).isEqualTo("/page#section");
        assertThat(response.getHeader("X-Inertia-Redirect")).isNull();
    }

    @Test
    void varyKeepsPriorValuesOnInertiaVisit() throws Exception {
        var request = new MockHttpServletRequest("GET", "/thing");
        request.addHeader("X-Inertia", "true");
        var response = run(request, 200, null, "Accept-Encoding");

        assertThat(response.getHeaders("Vary")).anySatisfy(v ->
            assertThat(v).contains("Accept-Encoding").contains("X-Inertia"));
    }

    private MockHttpServletResponse run(MockHttpServletRequest request, int status,
            String location, String vary) throws Exception {
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain(new jakarta.servlet.GenericServlet() {
            @Override
            public void service(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                var http = (jakarta.servlet.http.HttpServletResponse) res;
                http.setStatus(status);
                if (location != null) {
                    http.setHeader("Location", location);
                }
                if (vary != null) {
                    http.setHeader("Vary", vary);
                }
            }
        });
        filter.doFilter(request, response, chain);
        return response;
    }
}
