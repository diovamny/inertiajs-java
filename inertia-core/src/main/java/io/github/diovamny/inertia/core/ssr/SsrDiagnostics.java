package io.github.diovamny.inertia.core.ssr;

/**
 * Optional, typed diagnostic details that an SSR sidecar may include alongside
 * a render result (A03.5).
 *
 * <p>Inertia's sidecar wire contract is {@code {"head":[...],"body":"..."}}.
 * Some sidecar implementations additionally report {@code browserApi} and/or
 * {@code sourceLocation}. When present, adapters copy them into this holder
 * and keep them in <em>server-side</em> logs/diagnostics only. They are never
 * appended to the HTML document or the {@code data-page} payload sent to the
 * browser; the sidecar remains a trust boundary.</p>
 *
 * <p>This holder is deliberately framework-free and parser-agnostic: each
 * adapter parses its own payload type (Spring {@code tools.jackson}, Quarkus
 * {@link io.vertx.core.json.JsonObject}) and passes the extracted strings
 * here.</p>
 *
 * @param browserApi     browser API used by the sidecar at render time, or
 *                       {@code null} when not reported
 * @param sourceLocation source location reported by the sidecar, or
 *                       {@code null} when not reported
 */
public record SsrDiagnostics(String browserApi, String sourceLocation) {

    /** Shared empty value for sidecars that do not report diagnostics. */
    public static final SsrDiagnostics EMPTY = new SsrDiagnostics(null, null);

    /**
     * Build a holder, treating blank strings as absent.
     *
     * @param browserApi     reported browser API, may be {@code null}/blank
     * @param sourceLocation reported source location, may be {@code null}/blank
     * @return a holder, never {@code null}
     */
    public static SsrDiagnostics of(String browserApi, String sourceLocation) {
        return new SsrDiagnostics(clean(browserApi), clean(sourceLocation));
    }

    /** Whether either field was actually reported. */
    public boolean present() {
        return browserApi != null || sourceLocation != null;
    }

    /** A one-line, log-safe representation (never rendered to clients). */
    @Override
    public String toString() {
        return "SsrDiagnostics[browserApi=" + browserApi + ", sourceLocation=" + sourceLocation + "]";
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
