package io.github.diovamny.inertia.core.security;

import java.nio.charset.StandardCharsets;
import java.util.logging.Level;
import java.util.logging.Logger;

import io.github.diovamny.inertia.core.spi.PageMetricsRecorder;

/**
 * Enforces {@code inertia.max-page-bytes} on serialized page objects (§3.17
 * scenario 11) and warns early at {@code inertia.page-size-warning-bytes}.
 * Both adapters check the JSON <em>after</em> serialization and <em>before</em>
 * writing the response, so an oversized page fails closed with {@code 413}
 * however it was produced (JSON visit or initial HTML). A negative limit
 * disables the hard check; a negative warning threshold disables the warning.
 */
public final class PageSizeGuard {

    private static final Logger LOG = Logger.getLogger(PageSizeGuard.class.getName());

    private PageSizeGuard() {
    }

    /** Backward-compatible check without warning threshold or telemetry. */
    public static String check(String json, long maxBytes) {
        return check(json, maxBytes, -1, null, PageMetricsRecorder.noop());
    }

    /**
     * Check a serialized page payload against the limits.
     *
     * @param json the serialized page, may be {@code null}
     * @param maxBytes hard limit, negative disables
     * @param warnBytes early-warning threshold, negative disables
     * @param component component name used in logs and metrics
     * @param recorder optional metrics recorder, may be {@code null}
     * @return the input, for call-site chaining
     * @throws PageTooLargeException when the UTF-8 size exceeds the hard limit
     */
    public static String check(String json, long maxBytes, long warnBytes,
            String component, PageMetricsRecorder recorder) {
        if (json == null) {
            return null;
        }
        long bytes = utf8Bytes(json);
        var componentName = component != null ? component : "unknown";
        if (recorder != null) {
            recorder.recordPageSize(componentName, bytes);
        }
        if (warnBytes > 0 && bytes > warnBytes && (maxBytes < 0 || bytes <= maxBytes)) {
            LOG.log(Level.WARNING,
                "[INERTIA-PERF-WARN] Page component {0} payload is large: {1} bytes "
                    + "(warn threshold: {2} bytes). This can cause performance degradation "
                    + "or fail with HTTP 413 if it exceeds {3} bytes. Consider pagination, "
                    + "deferred props (Inertia.defer), or partial reloads.",
                new Object[] { componentName, bytes, warnBytes, maxBytes });
        }
        if (maxBytes >= 0 && bytes > maxBytes) {
            if (recorder != null) {
                recorder.recordOversizedPage(componentName, bytes, maxBytes);
            }
            throw new PageTooLargeException(bytes, maxBytes, component);
        }
        return json;
    }

    /** UTF-8 byte length of a serialized page. */
    public static long utf8Bytes(String json) {
        return json == null ? 0 : json.getBytes(StandardCharsets.UTF_8).length;
    }
}
