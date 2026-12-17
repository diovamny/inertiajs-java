package io.github.diovamny.spring.inertia.mvc;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.spring.inertia.internal.SpringFlashStore;
import io.github.diovamny.spring.inertia.protocol.PageObjectBuilder;

/** P0-3: a 304 must restore the flash drained while building the page. */
class InertiaFilterFlashRestoreUnitTest {

    private static final String BODY = "{\"component\":\"Dashboard\",\"props\":{}}";

    private final SpringFlashStore flashStore = new SpringFlashStore();
    private final InertiaFilter filter = new InertiaFilter(new InertiaProperties(), flashStore);

    @AfterEach
    void clearContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void matchingConditionalRequestReturns304AndRestoresDrainedFlash() throws Exception {
        var request = new MockHttpServletRequest("GET", "/dashboard");
        request.addHeader("X-Inertia", "true");
        request.addHeader("If-None-Match", etag(BODY));
        request.setAttribute(PageObjectBuilder.CONTEXT_FLASH_SNAPSHOT, Map.of("message", "Saved"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain(new jakarta.servlet.GenericServlet() {
            @Override
            public void service(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res)
                    throws java.io.IOException {
                var http = (jakarta.servlet.http.HttpServletResponse) res;
                http.setStatus(200);
                http.setHeader("X-Inertia", "true");
                http.getWriter().write(BODY);
            }
        });

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(304);
        assertThat(response.getHeader("ETag")).isEqualTo(etag(BODY));
        // H03: flash is merged back, not clobbered.
        assertThat(flashStore.hasData()).isTrue();
        assertThat(flashStore.drain()).containsEntry("message", "Saved");
    }

    @Test
    void empty200NonGetWithRefererRestoresFlashAndRedirects() throws Exception {
        var request = new MockHttpServletRequest("POST", "/dashboard");
        request.addHeader("X-Inertia", "true");
        request.addHeader("Referer", "http://localhost/users");
        request.setAttribute(PageObjectBuilder.CONTEXT_FLASH_SNAPSHOT, Map.of("message", "Saved"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain(new jakarta.servlet.GenericServlet() {
            @Override
            public void service(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res)
                    throws java.io.IOException {
                var http = (jakarta.servlet.http.HttpServletResponse) res;
                http.setStatus(200);
                // empty body
            }
        });

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(303);   // P1-4: empty-200 then 302->303 for POST
        assertThat(response.getHeader("Location")).isEqualTo("http://localhost/users");
        assertThat(flashStore.hasData()).isTrue();
        assertThat(flashStore.drain()).containsEntry("message", "Saved");
    }

    @Test
    void empty200GetWithRefererDoesNotRestoreFlash() throws Exception {
        var request = new MockHttpServletRequest("GET", "/dashboard");
        request.addHeader("Referer", "/users");
        request.setAttribute(PageObjectBuilder.CONTEXT_FLASH_SNAPSHOT, Map.of("message", "Saved"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain(new jakarta.servlet.GenericServlet() {
            @Override
            public void service(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res)
                    throws java.io.IOException {
                var http = (jakarta.servlet.http.HttpServletResponse) res;
                http.setStatus(200);
            }
        });

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(flashStore.hasData()).isFalse();
    }

    @Test
    void empty200NonGetWithoutRefererFallsBackToContextRootAndRestoresFlash() throws Exception {
        var request = new MockHttpServletRequest("POST", "/dashboard");
        request.addHeader("X-Inertia", "true");
        request.setContextPath("");   // root app; fallback = contextPath + "/"
        request.setAttribute(PageObjectBuilder.CONTEXT_FLASH_SNAPSHOT, Map.of("message", "Saved"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain(new jakarta.servlet.GenericServlet() {
            @Override
            public void service(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res)
                    throws java.io.IOException {
                var http = (jakarta.servlet.http.HttpServletResponse) res;
                http.setStatus(200);
            }
        });

        filter.doFilter(request, response, chain);

        // P1-4 unsafe empty-200: safe fallback = contextPath + "/"; then 302->303.
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("/");
        assertThat(flashStore.hasData()).isTrue();
        assertThat(flashStore.drain()).containsEntry("message", "Saved");
    }

    @Test
    void nonMatchingConditionalRequestKeepsFlashInThePage() throws Exception {
        var request = new MockHttpServletRequest("GET", "/dashboard");
        request.addHeader("X-Inertia", "true");
        request.addHeader("If-None-Match", "\"different\"");
        request.setAttribute(PageObjectBuilder.CONTEXT_FLASH_SNAPSHOT, Map.of("message", "Saved"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain(new jakarta.servlet.GenericServlet() {
            @Override
            public void service(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res)
                    throws java.io.IOException {
                var http = (jakarta.servlet.http.HttpServletResponse) res;
                http.setStatus(200);
                http.setHeader("X-Inertia", "true");
                http.getWriter().write(BODY);
            }
        });

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(flashStore.hasData()).isFalse();
    }

    private static String etag(String body) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256")
            .digest(body.getBytes(StandardCharsets.UTF_8));
        return "\"" + HexFormat.of().formatHex(digest) + "\"";
    }
}
