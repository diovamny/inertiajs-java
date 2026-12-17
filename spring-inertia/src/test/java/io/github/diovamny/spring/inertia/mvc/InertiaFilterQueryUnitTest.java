package io.github.diovamny.spring.inertia.mvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.spring.inertia.config.InertiaProperties;

/** PIT-visible coverage for QUERY redirect normalization (RFC 9110). */
class InertiaFilterQueryUnitTest {

    @Test
    void queryRedirectIsNormalizedToSeeOther() throws Exception {
        var filter = new InertiaFilter(new InertiaProperties(), mock(FlashStore.class));
        var request = new MockHttpServletRequest();
        request.setMethod("QUERY");
        // H01: redirect normalization is Inertia-only; non-Inertia routes
        // must keep their original 302.
        request.addHeader("X-Inertia", "true");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain(new jakarta.servlet.GenericServlet() {
            @Override
            public void service(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                var http = (jakarta.servlet.http.HttpServletResponse) res;
                http.setStatus(302);
                http.setHeader("Location", "/flash");
            }
        });

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("/flash");
    }
}
