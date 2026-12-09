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

import io.github.diovamny.inertia.core.spi.FlashStore;
import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.spring.inertia.protocol.PageObjectBuilder;

/** P1-4: robust If-None-Match + Vary + framework preconditions. */
class InertiaFilterIfNoneMatchUnitTest {

    private static final String BODY = "{\"component\":\"Dashboard\",\"props\":{}}";

    private final FlashStore flashStore = noopFlashStore();
    private final InertiaFilter filter;

    InertiaFilterIfNoneMatchUnitTest() {
        var props = new InertiaProperties();
        props.setLazyEtagEnabled(true);
        filter = new InertiaFilter(props, flashStore);
    }

    @AfterEach
    void clearContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static FlashStore noopFlashStore() {
        return new FlashStore() {
            @Override public void put(String key, Object value) { }
            @Override public void putAll(Map<String, Object> values) { }
            @Override public Object get(String key, Object defaultValue) { return defaultValue; }
            @Override public Object pull(String key, Object defaultValue) { return defaultValue; }
            @Override public Map<String, Object> drain() { return Map.of(); }
            @Override public boolean hasData() { return false; }
        };
    }

    private MockHttpServletResponse run(String method, String ifNoneMatch, int initialStatus,
            String body, String existingVary) throws Exception {
        var request = new MockHttpServletRequest(method, "/dashboard");
        request.addHeader("X-Inertia", "true");
        if (ifNoneMatch != null) request.addHeader("If-None-Match", ifNoneMatch);
        request.setAttribute(PageObjectBuilder.CONTEXT_FLASH_SNAPSHOT, Map.of("m", "s"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain(new jakarta.servlet.GenericServlet() {
            @Override
            public void service(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res)
                    throws java.io.IOException {
                var http = (jakarta.servlet.http.HttpServletResponse) res;
                http.setStatus(initialStatus);
                http.setHeader("X-Inertia", "true");
                if (existingVary != null) http.setHeader("Vary", existingVary);
                if (body != null) http.getWriter().write(body);
            }
        });
        filter.doFilter(request, response, chain);
        return response;
    }

    private static String etag() throws Exception {
        var digest = MessageDigest.getInstance("SHA-256").digest(BODY.getBytes(StandardCharsets.UTF_8));
        return "\"" + HexFormat.of().formatHex(digest) + "\"";
    }

    @Test
    void wildcardSingle() throws Exception {
        assertThat(run("GET", "*", 200, BODY, null).getStatus()).isEqualTo(304);
    }

    @Test
    void listWeakStrongMatch() throws Exception {
        var e = etag();
        assertThat(run("GET", "\"x\", " + e, 200, BODY, null).getStatus()).isEqualTo(304);   // strong
        assertThat(run("GET", "\"x\", W/" + e, 200, BODY, null).getStatus()).isEqualTo(304);   // weak
        assertThat(run("GET", e + " , \"y\"", 200, BODY, null).getStatus()).isEqualTo(304);
    }

    @Test
    void malformedNoMatchNoThrow() throws Exception {
        var e = etag();
        assertThat(run("GET", "W/" + e + "x", 200, BODY, null).getStatus()).isEqualTo(200);
        assertThat(run("GET", "\"unterminated", 200, BODY, null).getStatus()).isEqualTo(200);
        assertThat(run("GET", e + ",", 200, BODY, null).getStatus()).isEqualTo(200);
        assertThat(run("GET", "* , " + e, 200, BODY, null).getStatus()).isEqualTo(200);
        assertThat(run("GET", e + "x", 200, BODY, null).getStatus()).isEqualTo(200);
    }

    @Test
    void match304OnlyGetHead_otherMethods412() throws Exception {
        var e = etag();
        assertThat(run("GET", e, 200, BODY, null).getStatus()).isEqualTo(304);
        assertThat(run("HEAD", e, 200, BODY, null).getStatus()).isEqualTo(304);
        // unsafe POST/PUT/PATCH/DELETE etc: 412, never 304. But empty POST body
        // would convert empty-200; BODY non-empty here.
        assertThat(run("POST", e, 200, BODY, null).getStatus()).isEqualTo(412);
        assertThat(run("PUT", e, 200, BODY, null).getStatus()).isEqualTo(412);
        assertThat(run("DELETE", e, 200, BODY, null).getStatus()).isEqualTo(412);
        assertThat(run("PATCH", e, 200, BODY, null).getStatus()).isEqualTo(412);
    }

    @Test
    void inertiaEtagDoesNotOverrideFrameworkPreconditions() throws Exception {
        var e = etag();
        // Framework already returned 412 (If-Match / If-Unmodified-Since); leave it.
        var response412 = run("PUT", e, 412, null, null);
        assertThat(response412.getStatus()).isEqualTo(412);
        var response304 = run("GET", e, 412, null, null);
        assertThat(response304.getStatus()).isEqualTo(412);   // only runs ETag on 200
    }

    @Test
    void varyAdditiveCaseInsensitiveNoDuplicatesPreservesExistingAndWildcard() throws Exception {
        var response = run("GET", null, 200, BODY, "Accept-Encoding, x-inertia");
        var vary = response.getHeader("Vary");
        assertThat(vary).contains("Accept-Encoding");
        assertThat(vary).contains("x-inertia");
        assertThat(vary.toLowerCase()).contains("x-inertia");   // case-insensitive check
        // no duplicate X-Inertia
        assertThat(vary.toLowerCase().split("x-inertia", -1).length - 1).isEqualTo(1);

        var star = run("GET", null, 200, BODY, "*");
        assertThat(star.getHeader("Vary")).isEqualTo("*");
    }
}
