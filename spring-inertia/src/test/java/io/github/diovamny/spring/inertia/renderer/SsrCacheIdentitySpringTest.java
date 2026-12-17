package io.github.diovamny.spring.inertia.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.ObjectMapper;

import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.spring.inertia.internal.JacksonJsonProvider;
import io.github.diovamny.inertia.core.model.PageObject;

/**
 * A03.3: the SSR cache key is the page JSON plus the identity context derived
 * from the current request, so two sessions or locales never share a
 * personalized SSR fragment, and {@link SsrCachePolicy#NO_CACHE} isolates
 * responses that cannot be cached.
 */
class SsrCacheIdentitySpringTest {

    private static PageObject page() {
        return new PageObject("Home", Map.of("message", "Hello"), "/", "v1",
            null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /** Boot a sidecar that counts how often it is actually asked to render. */
    private static HttpServer sidecar(AtomicInteger renders) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/render", exchange -> {
            renders.incrementAndGet();
            var body = "{\"head\":[\"<title>t</title>\"],\"body\":\"<div>ssr</div>\"}"
                .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private HtmlRenderer rendererFor(String ssrUrl, SsrCachePolicy policy) {
        var properties = new InertiaProperties();
        properties.setSsrEnabled(true);
        properties.setSsrUrl(ssrUrl);
        var jsonProvider = new JacksonJsonProvider(new ObjectMapper());
        var nonces = new org.springframework.beans.factory.ObjectProvider<io.github.diovamny.inertia.core.spi.NonceProvider>() {
            @Override public io.github.diovamny.inertia.core.spi.NonceProvider getObject() {
                return null;
            }
        };
        var renderer = new HtmlRenderer(
            properties,
            jsonProvider,
            new SsrClient(properties, jsonProvider),
            nonces);
        renderer.setMetrics(io.github.diovamny.spring.inertia.metrics.InertiaMetrics.noop());
        renderer.setSsrCachePolicy(policy);
        return renderer;
    }

    /** Bind the current request so SsrCachePolicy can derive its identity. */
    private void withSession(String sessionId, String acceptLanguage) {
        var request = new MockHttpServletRequest();
        if (sessionId != null) {
            request.setSession(new org.springframework.mock.web.MockHttpSession(null, sessionId));
        }
        if (acceptLanguage != null) {
            request.addHeader("Accept-Language", acceptLanguage);
        }
        RequestContextHolder.setRequestAttributes(
            new ServletRequestAttributes(request, new MockHttpServletResponse()));
    }

    @Test
    void differentSessionsDoNotShareTheCachedFragment() throws Exception {
        var renders = new AtomicInteger();
        var server = sidecar(renders);
        try {
            var policy = new SsrCachePolicy();
            policy.setTtlMillis(Duration.ofMinutes(5).toMillis());
            var renderer = rendererFor(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/render", policy);

            withSession("1111111111111111", "en");
            assertTrue(renderer.render(page()).contains("<div>ssr</div>"));
            withSession("2222222222222222", "en");
            assertTrue(renderer.render(page()).contains("<div>ssr</div>"));

            assertEquals(2, renders.get(),
                "two different sessions must not share an SSR fragment");

            withSession("1111111111111111", "en");
            assertTrue(renderer.render(page()).contains("<div>ssr</div>"));
            assertEquals(2, renders.get(),
                "the first session's repeat must come from the cache");
        } finally {
            server.stop(0);
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void localeIsPartOfTheIdentity() throws Exception {
        var renders = new AtomicInteger();
        var server = sidecar(renders);
        try {
            var policy = new SsrCachePolicy();
            policy.setTtlMillis(Duration.ofMinutes(5).toMillis());
            var renderer = rendererFor(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/render", policy);

            withSession("1111111111111111", "en");
            renderer.render(page());
            withSession("1111111111111111", "es-MX");
            renderer.render(page());
            withSession("1111111111111111", "en");
            renderer.render(page());

            assertEquals(2, renders.get(),
                "one session with a different locale must not reuse the cached fragment");
        } finally {
            server.stop(0);
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void noCacheSentinelIsNeverStoredNorRead() throws Exception {
        var renders = new AtomicInteger();
        var server = sidecar(renders);
        try {
            var policy = new SsrCachePolicy();
            policy.setTtlMillis(Duration.ofMinutes(5).toMillis());
            policy.setIdentityContext(SsrCachePolicy.NO_CACHE);
            var renderer = rendererFor(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/render", policy);

            renderer.render(page());
            renderer.render(page());

            assertEquals(2, renders.get(),
                "a personalized response that cannot be isolated must never be cached");
        } finally {
            server.stop(0);
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void identityDerivesAHashedSessionNotTheRawId() {
        withSession("1111111111111111", "en");
        var derived = new SsrCachePolicy().identityContext();
        RequestContextHolder.resetRequestAttributes();

        assertTrue(derived.startsWith("s-"), "session identity must be hashed: " + derived);
        assertTrue(derived.endsWith("|en"), derived);
        assertTrue(!derived.contains("1111111111111111"),
            "the raw session id must never appear in the cache key");
    }
}
