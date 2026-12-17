package io.github.diovamny.inertia.core.testing;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts the page JSON embedded in the Inertia bootstrap HTML so test
 * utilities can assert on an initial document exactly as they do on the JSON
 * visit (A04.2).
 *
 * <p>The v3 bootstrap carries a single JSON script tag:</p>
 *
 * <pre>{@code
 * <script type="application/json" data-page="app">{...}</script>
 * }</pre>
 *
 * <p>The legacy v1/v2 root (a {@code data-page} attribute on {@code #app})
 * is intentionally rejected: v3-pure adapters do not emit it, so a test
 * parsing one is asserting the wrong document.</p>
 */
public final class HtmlBootstrap {

    private static final Pattern V3_SCRIPT = Pattern.compile(
        "<script[^>]*type=\"application/json\"[^>]*data-page=\"app\"[^>]*>(.*?)</script>",
        Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    /** Alternative attribute order (data-page before type). */
    private static final Pattern V3_SCRIPT_ALT = Pattern.compile(
        "<script[^>]*data-page=\"app\"[^>]*type=\"application/json\"[^>]*>(.*?)</script>",
        Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private static final Pattern LEGACY_ATTRIBUTE = Pattern.compile(
        "<div[^>]*data-page=", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private HtmlBootstrap() {
    }

    /**
     * Extract the page JSON from a bootstrap document.
     *
     * @param html the full HTML document (or fragment)
     * @return the page JSON, exactly as embedded
     * @throws IllegalArgumentException when the document carries no v3 script
     *         tag, or when it only carries the legacy v1/v2 root
     */
    public static String pageJson(String html) {
        if (html == null || html.isBlank()) {
            throw new IllegalArgumentException("bootstrap HTML is null or blank");
        }
        var matcher = V3_SCRIPT.matcher(html);
        if (!matcher.find()) {
            matcher = V3_SCRIPT_ALT.matcher(html);
            if (!matcher.find()) {
                if (LEGACY_ATTRIBUTE.matcher(html).find()) {
                    throw new IllegalArgumentException(
                        "legacy v1/v2 data-page attribute found; a v3-pure adapter "
                            + "never emits it");
                }
                throw new IllegalArgumentException(
                    "no Inertia v3 bootstrap script tag (data-page=\"app\") in the document");
            }
        }
        return matcher.group(1).trim();
    }

    /** Whether the document carries a v3 bootstrap script tag. */
    public static boolean hasPageJson(String html) {
        return html != null
            && (V3_SCRIPT.matcher(html).find() || V3_SCRIPT_ALT.matcher(html).find());
    }

    /** Whether the document carries the legacy v1/v2 bootstrap. */
    public static boolean isLegacy(String html) {
        return html != null && LEGACY_ATTRIBUTE.matcher(html).find();
    }
}