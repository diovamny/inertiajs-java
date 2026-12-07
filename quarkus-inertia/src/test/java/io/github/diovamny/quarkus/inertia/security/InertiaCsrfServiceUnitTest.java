package io.github.diovamny.quarkus.inertia.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class InertiaCsrfServiceUnitTest {

    private final InertiaCsrfService service = new InertiaCsrfService();

    @Test
    void queryIsSafeAndNotStateChanging() {
        assertThat(service.isStateChanging("QUERY")).isFalse();
        assertThat(service.isStateChanging("POST")).isTrue();
        assertThat(service.isStateChanging("PUT")).isTrue();
        assertThat(service.isStateChanging("PATCH")).isTrue();
        assertThat(service.isStateChanging("DELETE")).isTrue();
        assertThat(service.isStateChanging("GET")).isFalse();
        assertThat(service.isStateChanging("HEAD")).isFalse();
        assertThat(service.isStateChanging("OPTIONS")).isFalse();
    }

    @Test
    void lazyCookieEmissionSkipsIdempotentEcho() {
        assertThat(InertiaCsrfService.shouldEmitCookie(true, "GET", "abc", "abc")).isFalse();
        assertThat(InertiaCsrfService.shouldEmitCookie(true, "GET", "old", "abc")).isTrue();
        assertThat(InertiaCsrfService.shouldEmitCookie(true, "QUERY", "abc", "abc")).isTrue();
        assertThat(InertiaCsrfService.shouldEmitCookie(false, "GET", "abc", "abc")).isTrue();
    }
}
