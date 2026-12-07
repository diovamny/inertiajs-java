package io.github.diovamny.inertia.core.protocol;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.diovamny.inertia.core.model.AlwaysProp;

/**
 * Partial-reload prop filtering (protocol: partial reloads), aligned with
 * Rails {@code inertia-rails 3.24.0}.
 *
 * <p>Start with the always props; when {@code only} is present keep just the
 * selected props (dot notation included); then remove {@code except} props.
 * When both lists are absent the full set passes through. A selected prop keeps
 * its value even when {@code null}: {@code null} is a real value, never an
 * omission signal. Omissions use the explicit {@link #SKIP} marker.</p>
 *
 * <p>Lists and Java arrays preserve their length and indices: numeric path
 * segments address a single index, non-numeric segments do not invent
 * wildcards, and unselected map elements become {@code {}} while unselected
 * scalars become {@code null}. Primitive arrays are materialized as object
 * arrays when a {@code null} placeholder is required. {@link AlwaysProp}
 * survives at any depth.</p>
 */
public final class PartialFilter {

    /**
     * Explicit omission marker. Never use {@code null} as an omission signal:
     * {@code null} is a legitimate prop value.
     */
    public static final Object SKIP = new Object() {
        @Override
        public String toString() {
            return "<skip>";
        }
    };

    private static final Object NO_ALWAYS = new Object();

    private PartialFilter() {
    }

    /**
     * Whether the request targets the given component for a partial reload.
     *
     * @param requestComponent the {@code X-Inertia-Partial-Component} value, if any
     * @param pageComponent the component being rendered, if any
     * @return {@code true} when both name the same component
     */
    public static boolean matchesComponent(String requestComponent, String pageComponent) {
        return requestComponent != null && pageComponent != null
            && pageComponent.equals(requestComponent);
    }

    /**
     * Parse a comma-separated header value into an ordered, deduplicated set,
     * dropping blank segments.
     *
     * @param raw the raw header value, if any
     * @return the keys, empty when the header is absent
     */
    public static Set<String> parseCsv(String raw) {
        var keys = new LinkedHashSet<String>();
        if (raw == null) {
            return keys;
        }
        for (var part : raw.split(",")) {
            var trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                keys.add(trimmed);
            }
        }
        return keys;
    }

    /**
     * Parse a comma-separated header value into a list, dropping blanks.
     *
     * @param raw the raw header value, if any
     * @return the keys in header order, empty when the header is absent
     */
    public static List<String> parseCsvList(String raw) {
        return new ArrayList<>(parseCsv(raw));
    }

    /**
     * Filter props for a partial reload; always props survive unconditionally.
     *
     * @param props the full prop set
     * @param always keys that must always survive the filter
     * @param only keys requested via {@code X-Inertia-Partial-Data}
     * @param except keys excluded via {@code X-Inertia-Partial-Except}
     * @return the filtered map
     */
    public static Map<String, Object> filter(Map<String, Object> props,
            Map<String, Object> always, Set<String> only, Set<String> except) {
        var onlyKeys = only == null ? Set.<String>of() : only;
        var exceptKeys = except == null ? Set.<String>of() : except;

        Map<String, Object> result = new LinkedHashMap<>();
        if (always != null) {
            always.forEach((key, value) -> result.put(key, unwrap(value)));
        }
        if (props == null || props.isEmpty()) {
            return result;
        }
        if (onlyKeys.isEmpty() && exceptKeys.isEmpty()) {
            props.forEach((key, value) -> result.put(key, unwrap(value)));
            return result;
        }
        for (var entry : props.entrySet()) {
            var key = entry.getKey();
            if (exceptKeys.contains(key)) {
                continue;
            }
            if (!onlyKeys.isEmpty() && !isSelected(key, onlyKeys)) {
                continue;
            }
            var nestedOnly = matchingPrefixes(key, onlyKeys);
            var nestedExcept = matchingPrefixes(key, exceptKeys);
            if (nestedOnly.isEmpty() && nestedExcept.isEmpty()) {
                result.put(key, unwrap(entry.getValue()));
                continue;
            }
            var kept = filterNode(entry.getValue(), nestedOnly, nestedExcept);
            if (kept != SKIP) {
                result.put(key, kept);
            }
        }
        return result;
    }

    /**
     * Sub-paths of {@code patterns} below {@code key} ({@code key.rest}).
     *
     * @param key the parent prop name
     * @param patterns the dot-notation patterns
     * @return the remainders below the parent, possibly empty
     */
    public static Set<String> matchingPrefixes(String key, Set<String> patterns) {
        var result = new LinkedHashSet<String>();
        for (var pattern : patterns) {
            if (pattern.startsWith(key + ".")) {
                var rest = pattern.substring(key.length() + 1);
                if (!rest.isEmpty()) {
                    result.add(rest);
                }
            }
        }
        return result;
    }

    /**
     * Whether {@code key} is selected by exact or parent match.
     *
     * @param key the prop name
     * @param patterns the dot-notation patterns
     * @return {@code true} on exact match or when a pattern nests below it
     */
    public static boolean isSelected(String key, Set<String> patterns) {
        for (var pattern : patterns) {
            if (pattern.equals(key) || pattern.startsWith(key + ".")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether {@code key} is excluded by exact match.
     *
     * @param key the prop name
     * @param exceptPatterns the exclusion patterns
     * @return {@code true} on exact match
     */
    public static boolean isExcluded(String key, Set<String> exceptPatterns) {
        return exceptPatterns.contains(key);
    }

    private static Object filterNode(Object value, Set<String> onlyPaths, Set<String> exceptPaths) {
        if (value instanceof AlwaysProp<?> always) {
            return always.value();
        }
        if (value instanceof Map<?, ?> map) {
            return filterMap(map, onlyPaths, exceptPaths);
        }
        if (value instanceof List<?> list) {
            return filterSequence(list, false, onlyPaths, exceptPaths);
        }
        if (value != null && value.getClass().isArray()) {
            return filterSequence(value, true, onlyPaths, exceptPaths);
        }
        // A scalar cannot satisfy a nested selection.
        return onlyPaths.isEmpty() ? value : SKIP;
    }

    private static Object filterMap(Map<?, ?> map, Set<String> onlyPaths, Set<String> exceptPaths) {
        boolean originallyEmpty = map.isEmpty();
        Map<String, Object> result = new LinkedHashMap<>();
        for (var child : map.entrySet()) {
            var childKey = String.valueOf(child.getKey());
            var childValue = child.getValue();
            if (childValue instanceof AlwaysProp<?> always) {
                result.put(childKey, always.value());
                continue;
            }
            if (exceptPaths.contains(childKey)) {
                continue;
            }
            if (!onlyPaths.isEmpty() && !isSelected(childKey, onlyPaths)) {
                continue;
            }
            var childOnly = matchingPrefixes(childKey, onlyPaths);
            var childExcept = matchingPrefixes(childKey, exceptPaths);
            Object kept;
            if (childOnly.isEmpty() && childExcept.isEmpty()) {
                kept = unwrap(childValue);
            } else {
                kept = filterNode(childValue, childOnly, childExcept);
            }
            if (kept != SKIP) {
                result.put(childKey, kept);
            }
        }
        if (!originallyEmpty && result.isEmpty()) {
            return SKIP;
        }
        return result;
    }

    private static Object filterSequence(Object sequence, boolean isArray,
            Set<String> onlyPaths, Set<String> exceptPaths) {
        int length = isArray ? Array.getLength(sequence) : ((List<?>) sequence).size();
        Object[] result = new Object[length];
        for (int i = 0; i < length; i++) {
            var element = isArray ? Array.get(sequence, i) : ((List<?>) sequence).get(i);
            result[i] = filterElement(element, String.valueOf(i), onlyPaths, exceptPaths);
        }
        return isArray ? result : new ArrayList<>(Arrays.asList(result));
    }

    private static Object filterElement(Object element, String index,
            Set<String> onlyPaths, Set<String> exceptPaths) {
        if (element instanceof AlwaysProp<?> always) {
            return always.value();
        }
        if (exceptPaths.contains(index)) {
            // Whole element excluded: maps become {}, scalars null.
            return element instanceof Map<?, ?> ? Map.of() : null;
        }

        boolean exactSelected = onlyPaths.contains(index);
        var effectiveOnly = new LinkedHashSet<String>();
        var effectiveExcept = new LinkedHashSet<String>();

        for (var pattern : onlyPaths) {
            var first = firstSegment(pattern);
            if (first.equals(index)) {
                var rest = restAfterFirst(pattern);
                if (!rest.isEmpty()) {
                    effectiveOnly.add(rest);
                }
            } else if (!isIndexSegment(first)) {
                effectiveOnly.add(pattern);
            }
        }
        for (var pattern : exceptPaths) {
            var first = firstSegment(pattern);
            if (first.equals(index)) {
                var rest = restAfterFirst(pattern);
                if (!rest.isEmpty()) {
                    effectiveExcept.add(rest);
                }
            } else if (!isIndexSegment(first)) {
                effectiveExcept.add(pattern);
            }
        }

        boolean selected = onlyPaths.isEmpty() || exactSelected || !effectiveOnly.isEmpty();
        if (!selected) {
            return placeholder(element);
        }

        if (element instanceof Map<?, ?> || element instanceof List<?>
                || (element != null && element.getClass().isArray())) {
            var kept = filterNode(element, effectiveOnly, effectiveExcept);
            return kept == SKIP ? placeholder(element) : kept;
        }

        // Scalar element: only an exact index selection keeps it.
        if (!onlyPaths.isEmpty() && !exactSelected) {
            return placeholder(element);
        }
        return element;
    }

    private static Object placeholder(Object element) {
        var always = collectAlways(element);
        if (always != NO_ALWAYS) {
            return always;
        }
        return element instanceof Map<?, ?> ? Map.of() : null;
    }

    /**
     * Collect the {@link AlwaysProp} values contained in a value, preserving
     * map/list shape. Returns {@link #NO_ALWAYS} when there is none.
     */
    private static Object collectAlways(Object value) {
        if (value instanceof AlwaysProp<?> always) {
            return always.value();
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (var child : map.entrySet()) {
                var nested = collectAlways(child.getValue());
                if (nested != NO_ALWAYS) {
                    result.put(String.valueOf(child.getKey()), nested);
                }
            }
            return result.isEmpty() ? NO_ALWAYS : result;
        }
        if (value instanceof List<?> list) {
            Object[] result = new Object[list.size()];
            boolean any = false;
            for (int i = 0; i < list.size(); i++) {
                var nested = collectAlways(list.get(i));
                if (nested != NO_ALWAYS) {
                    any = true;
                    result[i] = nested;
                }
            }
            return any ? new ArrayList<>(Arrays.asList(result)) : NO_ALWAYS;
        }
        if (value != null && value.getClass().isArray()) {
            int length = Array.getLength(value);
            Object[] result = new Object[length];
            boolean any = false;
            for (int i = 0; i < length; i++) {
                var nested = collectAlways(Array.get(value, i));
                if (nested != NO_ALWAYS) {
                    any = true;
                    result[i] = nested;
                }
            }
            return any ? result : NO_ALWAYS;
        }
        return NO_ALWAYS;
    }

    private static Object unwrap(Object value) {
        return value instanceof AlwaysProp<?> always ? always.value() : value;
    }

    private static String firstSegment(String pattern) {
        var dot = pattern.indexOf('.');
        return dot < 0 ? pattern : pattern.substring(0, dot);
    }

    private static String restAfterFirst(String pattern) {
        var dot = pattern.indexOf('.');
        return dot < 0 ? "" : pattern.substring(dot + 1);
    }

    private static boolean isIndexSegment(String segment) {
        if (segment.isEmpty()) {
            return false;
        }
        for (int i = 0; i < segment.length(); i++) {
            if (!Character.isDigit(segment.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
