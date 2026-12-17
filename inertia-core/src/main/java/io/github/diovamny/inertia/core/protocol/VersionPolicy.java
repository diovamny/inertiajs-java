package io.github.diovamny.inertia.core.protocol;

/**
 * Asset-version staleness decision (protocol: asset versioning).
 *
 * <p>A mismatch on a {@code GET} Inertia request (including prefetches and
 * background polls) produces {@code 409} with the current version, so the
 * client reloads fresh assets. A response received in the background is the
 * client's decision to make: it keeps the active page and the next navigation
 * obtains current resources. Non-{@code GET} requests never 409 (the
 * follow-up {@code GET} redirect still may). Missing versions on either side
 * mean "untracked", never stale.</p>
 */
public final class VersionPolicy {

    private VersionPolicy() {
    }

    /**
     * Whether the request carries a stale asset version.
     *
     * <p>Every GET Inertia request is subject to the comparison, including
     * prefetches and background polls: a stale prefetch answers {@code 409}
     * and the client decides what to do with a response received in the
     * background (it keeps the active page and the next navigation reloads
     * fresh assets). Non-{@code GET} requests never 409; the follow-up GET
     * redirect still may.</p>
     *
     * @param method the HTTP method, case-insensitive ({@code GET} expected)
     * @param clientVersion the {@code X-Inertia-Version} value, if any
     * @param serverVersion the current asset version, if any
     * @param requireClientHeader whether an absent/blank client version is stale
     * @return {@code true} when the server must answer {@code 409}
     */
    public static boolean isStale(String method, String clientVersion, String serverVersion,
            boolean requireClientHeader) {
        if (method == null || !"GET".equalsIgnoreCase(method)) {
            return false;
        }
        if (serverVersion == null) {
            return false;
        }
        if (clientVersion == null || clientVersion.isBlank()) {
            return requireClientHeader;
        }
        return !clientVersion.equals(serverVersion);
    }

    /**
     * The {@code 409} control payload for a stale version.
     *
     * @param location the URL the client must visit
     * @param serverVersion the current asset version
     */
    public record VersionMismatch(String location, String serverVersion) {
    }

    /**
     * Build the {@code 409} control payload for a stale version.
     *
     * @param url the request URL (reload target)
     * @param serverVersion the current asset version
     * @return the mismatch payload
     */
    public static VersionMismatch mismatch(String url, String serverVersion) {
        return new VersionMismatch(url, serverVersion);
    }
}
