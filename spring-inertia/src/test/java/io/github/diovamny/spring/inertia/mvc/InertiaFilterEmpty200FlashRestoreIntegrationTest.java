package io.github.diovamny.spring.inertia.mvc;

import static org.assertj.core.api.Assertions.assertThat;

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

/**
 * A-08a drain-and-restore proof: flash drained while building the page must
 * not be lost when an empty 200 response is turned into a redirect. The flash
 * is restored to the store so the next real page can consume it.
 */
class InertiaFilterEmpty200FlashRestoreIntegrationTest {

    @AfterEach
    void clearContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void empty200RestoresDrainedFlashForNextPage() throws Exception {
        var request = new MockHttpServletRequest("POST", "/users");
        request.addHeader("X-Inertia", "true");   // H01: conversion is Inertia-only
        request.addHeader("Referer", "http://localhost/users/new");   // absolute, same-origin (P1-4)
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        var flashStore = new SpringFlashStore();
        var filter = new InertiaFilter(new InertiaProperties(), flashStore);

        // Flash was written before rendering (e.g. controller inertia.flash(...))
        flashStore.put("success", "User created");

        // PageObjectBuilder drains flash while building the page and stores a snapshot;
        // here the controller returns an empty 200 instead of a rendered page.
        var drained = flashStore.drain();   // session flash removed
        request.setAttribute(PageObjectBuilder.CONTEXT_FLASH_SNAPSHOT, drained);
        assertThat(flashStore.hasData()).isFalse();   // drained: store empty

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

        // P1-4 filter order: empty-200 conversion first, then 302 -> 303.
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("http://localhost/users/new");
        // Flash must survive for the next real page (drain-and-restore).
        assertThat(flashStore.hasData()).isTrue();
        assertThat(flashStore.drain()).containsEntry("success", "User created");
    }
}
