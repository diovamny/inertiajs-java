package io.github.diovamny.inertia.core.ssr;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

/**
 * A03.3: the SSR cache key is (page JSON, identity context). Public pages
 * share one entry; different sessions / locales keep separate fragments, and
 * alternating concurrent sessions never mix data.
 */
class SsrResponseCacheIdentityTest {

    private static final String PUBLIC_PAGE = "{\"component\":\"Welcome\",\"version\":\"v1\"}";

    @Test
    void keysDifferByIdentityContext() {
        assertThat(SsrResponseCache.key(PUBLIC_PAGE, "session-a"))
            .isNotEqualTo(SsrResponseCache.key(PUBLIC_PAGE, "session-b"));
        assertThat(SsrResponseCache.key(PUBLIC_PAGE, "session-a"))
            .isNotEqualTo(SsrResponseCache.key(PUBLIC_PAGE, "es-MX"));
        assertThat(SsrResponseCache.key(PUBLIC_PAGE, null))
            .isEqualTo(SsrResponseCache.key(PUBLIC_PAGE, ""));
    }

    @Test
    void publicPagesShareOneCacheEntry() {
        var cache = new SsrResponseCache(10);
        cache.put(PUBLIC_PAGE, "<div>public</div>", List.of(), "", 5, TimeUnit.MINUTES);

        assertThat(cache.get(PUBLIC_PAGE, "").orElseThrow().body()).isEqualTo("<div>public</div>");
        assertThat(cache.get(PUBLIC_PAGE, null).orElseThrow().body()).isEqualTo("<div>public</div>");
        assertThat(cache.size()).isEqualTo(1);
    }

    @Test
    void differentSessionsDoNotShareFragments() {
        var cache = new SsrResponseCache(10);
        cache.put(PUBLIC_PAGE, "<div>alice</div>", List.of(), "session-alice", 5, TimeUnit.MINUTES);
        cache.put(PUBLIC_PAGE, "<div>bob</div>", List.of(), "session-bob", 5, TimeUnit.MINUTES);

        assertThat(cache.get(PUBLIC_PAGE, "session-alice").orElseThrow().body()).isEqualTo("<div>alice</div>");
        assertThat(cache.get(PUBLIC_PAGE, "session-bob").orElseThrow().body()).isEqualTo("<div>bob</div>");
        assertThat(cache.get(PUBLIC_PAGE, "session-carol")).isEmpty();
        assertThat(cache.size()).isEqualTo(2);
    }

    @Test
    void versionAndFlashArePartOfThePageJsonKey() {
        var cache = new SsrResponseCache(10);
        var v1 = PUBLIC_PAGE;
        var v2 = PUBLIC_PAGE.replace("v1", "v2");
        var withFlash = PUBLIC_PAGE.replace("}", ",\"flash\":{\"hello\":\"world\"}}");
        cache.put(v1, "v1-body", List.of(), "", 5, TimeUnit.MINUTES);
        cache.put(v2, "v2-body", List.of(), "", 5, TimeUnit.MINUTES);
        cache.put(withFlash, "flash-body", List.of(), "", 5, TimeUnit.MINUTES);

        assertThat(cache.get(v1).orElseThrow().body()).isEqualTo("v1-body");
        assertThat(cache.get(v2).orElseThrow().body()).isEqualTo("v2-body");
        assertThat(cache.get(withFlash).orElseThrow().body()).isEqualTo("flash-body");
        assertThat(cache.size()).isEqualTo(3);
    }

    @Test
    void alternatingConcurrentSessionsNeverMixData() throws Exception {
        var cache = new SsrResponseCache(10);
        var sessions = List.of("s1", "s2", "s3", "s4");
        for (var session : sessions) {
            cache.put(PUBLIC_PAGE, "<div data-user=\"" + session + "\">" + session + "</div>",
                List.of(), session, 5, TimeUnit.MINUTES);
        }

        var start = new CountDownLatch(1);
        var done = new CountDownLatch(sessions.size() * 50);
        var error = new AtomicReference<Throwable>();
        var threads = new java.util.ArrayList<Thread>();
        for (int i = 0; i < sessions.size(); i++) {
            final var session = sessions.get(i);
            var thread = new Thread(() -> {
                try {
                    start.await();
                    for (int n = 0; n < 50; n++) {
                        var entry = cache.get(PUBLIC_PAGE, session).orElseThrow();
                        if (!entry.body().contains("data-user=\"" + session + "\"")) {
                            error.compareAndSet(null, new AssertionError("mixed data for " + session + ": " + entry.body()));
                        }
                        done.countDown();
                    }
                } catch (Throwable t) {
                    error.compareAndSet(null, t);
                    done.countDown();
                }
            });
            threads.add(thread);
            thread.start();
        }
        start.countDown();
        assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        for (var thread : threads) {
            thread.join(1000);
        }
        assertThat(error.get()).isNull();
    }
}
