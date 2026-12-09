package io.github.diovamny.inertia.core.protocol;

import java.util.ArrayList;
import java.util.List;

/**
 * RFC-style {@code If-None-Match} evaluation (P1-4).
 *
 * <p>Supports a single {@code *}, a list of entity-tags, weak ({@code W/})
 * and strong tags, quoted opaque-tags containing commas, and malformed
 * rejection (no match, never throws). Matching is <em>weak</em>: the
 * {@code W/} prefix is ignored; the opaque-tag itself must match. Caller
 * applies status semantics ({@code 304} for GET/HEAD; {@code 412} for other
 * methods) and framework preconditions.</p>
 */
public final class IfNoneMatch {

    private IfNoneMatch() {
    }

    /** Entity tag parsed from a header/value. */
    public record EntityTag(boolean weak, String opaqueTag /* including quotes */) { }

    /**
     * Whether {@code header} matches {@code currentEtag} under weak comparison.
     *
     * @param header     raw {@code If-None-Match} header value, may be {@code null}
     * @param currentEtag current entity-tag, e.g. {@code "\"abc\""}; may include {@code W/}
     * @return {@code true} only on a syntactically valid matching header
     */
    public static boolean matchesIfNoneMatch(String header, String currentEtag) {
        if (header == null || currentEtag == null || currentEtag.isBlank()) return false;
        var trimmedHeader = trimOws(header);
        if (trimmedHeader.isEmpty()) return false;

        // `*` is a single valid value; never `* , "x"` nor `*x`.
        if (trimmedHeader.equals("*")) return true;

        var current = parseSingleEntityTag(trimmedHeader.isEmpty() ? "" : currentEtag.trim(), false);
        if (current == null) return false;

        var tags = parseEntityTagList(header);
        if (tags == null || tags.isEmpty()) return false;
        for (var tag : tags) {
            if (tag.opaqueTag().equals(current.opaqueTag())) return true;   // weak match ignores W/
        }
        return false;
    }

    /** Parse a comma-separated entity-tag list; {@code null} when malformed. */
    public static List<EntityTag> parseEntityTagList(String header) {
        if (header == null) return null;
        int i = 0;
        int n = header.length();
        var result = new ArrayList<EntityTag>();

        i = skipOws(header, i);
        if (i >= n) return null;
        // `*` single wildcard
        if (header.charAt(i) == '*') {
            i = skipOws(header, i + 1);
            if (i != n) return null;
            result.add(new EntityTag(false, "*"));
            return result;
        }

        while (i < n) {
            i = skipOws(header, i);
            if (i >= n) return null;
            boolean weak = false;
            if (header.charAt(i) == 'W' && i + 1 < n && header.charAt(i + 1) == '/') {
                weak = true;
                i += 2;   // `W/"x"`, no space between W/ and quote
            }
            if (i >= n || header.charAt(i) != '"') return null;   // malformed tag
            int quoteStart = i;
            i++;   // opening quote
            while (i < n && header.charAt(i) != '"') {
                char c = header.charAt(i);
                if (Character.isISOControl(c)) return null;
                i++;
            }
            if (i >= n) return null;   // unclosed quote
            // closing quote
            String opaqueTag = header.substring(quoteStart, i + 1);   // includes quotes
            i++;
            i = skipOws(header, i);
            // validate opaque tag content (no DQUOTE inside by construction; backslash allowed per etagc)
            if (!isValidOpaqueTag(opaqueTag)) return null;
            result.add(new EntityTag(weak, opaqueTag));
            if (i == n) break;
            if (header.charAt(i) != ',') return null;
            i++;   // comma
            i = skipOws(header, i);
            if (i == n) return null;   // trailing comma
            // Commas inside quoted opaque tags were consumed inside scanning, so
            // reaching here means a real list separator.
        }
        return result;
    }

    /** Parse exactly one entity-tag. */
    public static EntityTag parseSingleEntityTag(String value, boolean allowWildcard) {
        if (value == null) return null;
        var trimmed = trimOws(value);
        if (trimmed.isEmpty()) return null;
        if (allowWildcard && trimmed.equals("*")) return new EntityTag(false, "*");
        var list = parseEntityTagList(trimmed);
        if (list == null || list.size() != 1) return null;
        if (list.get(0).opaqueTag().equals("*")) return null;
        return list.get(0);
    }

    private static boolean isValidOpaqueTag(String quoted) {
        // `quoted` includes surrounding quotes; inside can't contain `"` by
        // construction; reject ISO controls; printable ASCII + obs-text ok.
        if (quoted.length() < 2) return false;
        if (quoted.charAt(0) != '"' || quoted.charAt(quoted.length() - 1) != '"') return false;
        for (int i = 1; i < quoted.length() - 1; i++) {
            char c = quoted.charAt(i);
            if (Character.isISOControl(c)) return false;
            if (c == '"') return false;
        }
        return true;
    }

    private static int skipOws(String value, int i) {
        while (i < value.length() && (value.charAt(i) == ' ' || value.charAt(i) == '\t')) i++;
        return i;
    }

    private static String trimOws(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && (value.charAt(start) == ' ' || value.charAt(start) == '\t')) start++;
        while (end > start && (value.charAt(end - 1) == ' ' || value.charAt(end - 1) == '\t')) end--;
        return value.substring(start, end);
    }
}
