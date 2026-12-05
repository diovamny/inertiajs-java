package io.github.diovamny.inertia.core.security;

/**
 * A rendered page object exceeded {@code inertia.max-page-bytes} (§3.17
 * scenario 11). Adapters translate this into {@code 413 Content Too Large}
 * instead of serving (or OOM-ing on) an unbounded payload. The message is
 * safe to log; renderers never include prop data in it.
 */
public class PageTooLargeException extends RuntimeException {

    private final long bytes;
    private final long maxBytes;
    private final String component;

    public PageTooLargeException(long bytes, long maxBytes) {
        this(bytes, maxBytes, null);
    }

    public PageTooLargeException(long bytes, long maxBytes, String component) {
        super("Inertia page too large" + (component == null ? "" : " for component '" + component + "'")
            + ": " + bytes + " bytes exceeds max-page-bytes=" + maxBytes);
        this.bytes = bytes;
        this.maxBytes = maxBytes;
        this.component = component;
    }

    /** Actual serialized size in bytes. */
    public long bytes() {
        return bytes;
    }

    /** Configured limit in bytes. */
    public long maxBytes() {
        return maxBytes;
    }

    /** Component that was rejected, when the adapter supplied it. */
    public String component() {
        return component;
    }
}
