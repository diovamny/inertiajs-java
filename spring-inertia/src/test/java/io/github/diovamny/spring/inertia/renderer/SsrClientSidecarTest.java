package io.github.diovamny.spring.inertia.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import io.github.diovamny.spring.inertia.config.InertiaProperties;
import io.github.diovamny.spring.inertia.internal.JacksonJsonProvider;
import io.github.diovamny.inertia.core.model.PageObject;

class SsrClientSidecarTest {

    private static PageObject page() {
        return new PageObject("Home", Map.of("message", "Hello"), "/", "v1",
            null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    private static SsrClient clientFor(String ssrUrl) {
        return clientFor(ssrUrl, Duration.ofSeconds(2), Duration.ofSeconds(2));
    }

    private static SsrClient clientFor(String ssrUrl, Duration connect, Duration read) {
        var properties = new InertiaProperties();
        properties.setSsrUrl(ssrUrl);
        properties.setSsrConnectTimeout(connect);
        properties.setSsrReadTimeout(read);
        return new SsrClient(properties, new JacksonJsonProvider(new ObjectMapper()));
    }

    @Test
    void configuredReadTimeoutIsApplied() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/render", exchange -> {
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            var url = "http://127.0.0.1:" + server.getAddress().getPort() + "/render";
            var result = clientFor(url, Duration.ofMillis(200), Duration.ofMillis(100)).render(page());
            assertTrue(result.isEmpty());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void validSidecarRenders() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/render", exchange -> {
            var body = "{\"head\":[\"<title>t</title>\"],\"body\":\"<div>ssr</div>\"}"
                .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var result = clientFor("http://127.0.0.1:" + server.getAddress().getPort() + "/render")
                .render(page());
            assertTrue(result.isPresent());
            assertEquals("<div>ssr</div>", result.get().body());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void redirectIsNeverFollowedAndFallsBackToCsr() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/render", exchange -> {
            exchange.getResponseHeaders().add("Location", "http://127.0.0.1:9/evil");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.start();
        try {
            var result = clientFor("http://127.0.0.1:" + server.getAddress().getPort() + "/render")
                .render(page());
            assertTrue(result.isEmpty(), "a 302 sidecar must fall back to CSR, never follow");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void invalidBodyFallsBackToCsr() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/render", exchange -> {
            var body = "not-json".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var result = clientFor("http://127.0.0.1:" + server.getAddress().getPort() + "/render")
                .render(page());
            assertTrue(result.isEmpty());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void downSidecarFallsBackToCsr() {
        var result = clientFor("http://127.0.0.1:9/render").render(page());
        assertTrue(result.isEmpty());
    }

    @Test
    void errorStatusBodyIsNeverSurfaced() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/render", exchange -> {
            var body = "{\"body\":\"<div>secret-sidecar-body</div>\"}"
                .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(500, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var result = clientFor("http://127.0.0.1:" + server.getAddress().getPort() + "/render")
                .render(page());
            assertTrue(result.isEmpty(), "a failed SSR response must fall back to CSR");
        } finally {
            server.stop(0);
        }
    }
}
