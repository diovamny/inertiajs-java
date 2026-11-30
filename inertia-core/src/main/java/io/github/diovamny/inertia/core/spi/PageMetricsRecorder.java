package io.github.diovamny.inertia.core.spi;

/**
 * Optional telemetry hook for serialized page sizes. Implementations must be
 * cheap and no-op when the framework has no metrics registry.
 */
public interface PageMetricsRecorder {

    /** Record the UTF-8 size of a serialized page. */
    void recordPageSize(String component, long bytes);

    /** Record a page rejected by {@code inertia.max-page-bytes}. */
    void recordOversizedPage(String component, long bytes, long maxBytes);

    /** No-op recorder used when no registry is configured. */
    static PageMetricsRecorder noop() {
        return new PageMetricsRecorder() {
            @Override
            public void recordPageSize(String component, long bytes) {
            }

            @Override
            public void recordOversizedPage(String component, long bytes, long maxBytes) {
            }
        };
    }
}
