package io.github.diovamny.inertia.core.compat;

import java.util.regex.Pattern;

/**
 * Fail-fast check for legacy Inertia v1/v2 root templates.
 *
 * <p>The v3 bootstrap carries the page object in a
 * {@code <script type="application/json" data-page="app">} tag and leaves an
 * empty {@code <div id="app"></div>}. A {@code data-page} attribute on the
 * mount {@code <div>} belongs to v1/v2 and produces a duplicate, unsafely
 * encoded payload. The detector rejects it with an actionable message.</p>
 */
public final class LegacyBootstrapDetector {

    private static final Pattern LEGACY_MOUNT = Pattern.compile(
        "<div\\b[^>]*\\bdata-page\\s*=", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final String GUIDE =
        "https://github.com/diovamny/inertiajs-java/blob/main/docs/migration-from-inertia-v1-v2.md";

    private LegacyBootstrapDetector() {
    }

    /** Reject legacy markup; accept the v3 script-tag bootstrap. */
    public static void assertNotLegacyTemplate(String htmlTemplate) {
        if (htmlTemplate == null || !LEGACY_MOUNT.matcher(htmlTemplate).find()) {
            return;
        }
        throw new InertiaLegacyTemplateException(
            "Detected legacy Inertia v1/v2 template syntax ('<div data-page=...>'). "
                + "inertiajs-java is v3-only. Replace it with "
                + "'<script type=\"application/json\" data-page=\"app\">' and an empty "
                + "'<div id=\"app\"></div>'. See: " + GUIDE);
    }
}
