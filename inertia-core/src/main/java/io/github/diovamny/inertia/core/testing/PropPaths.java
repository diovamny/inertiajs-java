package io.github.diovamny.inertia.core.testing;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Framework-agnostic navigation and diffing over parsed page-prop trees
 * (nested {@link Map}s and {@link List}s). Backs the {@code where},
 * {@code has}, {@code missing} and {@code dumpDiff} testing-DSL assertions
 * in both adapters.
 *
 * <p>Paths use dots with optional list indexes: {@code users.data[0].name}.
 * </p>
 */
public final class PropPaths {

    private PropPaths() {
    }

    /**
     * Resolve a path against a prop tree.
     *
     * <p>Dots separate segments. A segment may address a list/array position
     * either as a bare numeric segment ({@code rows.0.name}) or with brackets
     * ({@code rows[0].name} / {@code users.data[0].name}).</p>
     *
     * @param root the root map (may be {@code null})
     * @param path dot path with optional numeric or {@code [n]} indexes
     * @return the value, or {@code null} when any segment is missing
     */
    public static Object navigate(Object root, String path) {
        var result = resolve(root, path);
        return result == MISSING ? null : result;
    }

    /**
     * Whether a path is present, even when its value is explicitly
     * {@code null}. Uses {@link Map#containsKey(Object)} for the final map
     * segment and range checks for list/array indexes.
     *
     * @param root the root map (may be {@code null})
     * @param path dot path with optional numeric or {@code [n]} indexes
     * @return {@code true} when every segment exists
     */
    public static boolean contains(Object root, String path) {
        return resolve(root, path) != MISSING;
    }

    /** Wire marker used by Inertia 3.8.0 to revive big integers. */
    public static final String BIGINT_MARKER = "$bigint";

    /**
     * Whether a resolved prop value is the {@code {"$bigint":"..."}} marker
     * (which any JSON mapper decodes as a map).
     *
     * @param value the resolved value
     * @return {@code true} when the value carries the marker
     */
    public static boolean isBigIntMarker(Object value) {
        return value instanceof Map<?, ?> map
            && map.size() == 1
            && map.containsKey(BIGINT_MARKER);
    }

    /**
     * The decimal digits of a {@code $bigint} marker, or {@code null} when the
     * value is not one. Digits are returned as text so an assertion compares
     * them exactly instead of round-tripping through a JavaScript number.
     *
     * @param value the resolved value
     * @return the decimal string, or {@code null}
     */
    public static String bigIntDigits(Object value) {
        if (!isBigIntMarker(value)) {
            return null;
        }
        var digits = ((Map<?, ?>) value).get(BIGINT_MARKER);
        return digits == null ? null : String.valueOf(digits);
    }

    /**
     * A value is an explicit {@code null} in the wire payload: the key is
     * present and maps to {@code null}. Distinguishes it from a missing key
     * ({@link #contains} is {@code false}).
     *
     * @param value the resolved value
     * @return {@code true} when the value is {@code null}
     */
    public static boolean isNullValue(Object value) {
        return value == null;
    }

    private static final Object MISSING = new Object();

    private static Object resolve(Object root, String path) {
        if (root == null || path == null || path.isBlank()) {
            return MISSING;
        }
        Object current = root;
        for (var segment : path.split("\\.")) {
            if (current == null) {
                return MISSING;
            }
            var bracket = segment.indexOf('[');
            var head = bracket < 0 ? segment : segment.substring(0, bracket);
            if (!head.isEmpty()) {
                current = step(current, head);
                if (current == MISSING) {
                    return MISSING;
                }
            } else if (!(current instanceof List<?>) && !(current instanceof Object[])) {
                return MISSING;
            }
            if (bracket >= 0) {
                var rest = segment.substring(bracket);
                while (rest.startsWith("[")) {
                    var end = rest.indexOf(']');
                    if (end < 0) {
                        return MISSING;
                    }
                    int index;
                    try {
                        index = Integer.parseInt(rest.substring(1, end));
                    } catch (NumberFormatException e) {
                        return MISSING;
                    }
                    current = index(current, index);
                    if (current == MISSING) {
                        return MISSING;
                    }
                    rest = rest.substring(end + 1);
                }
                if (!rest.isEmpty()) {
                    return MISSING;
                }
            }
        }
        return current;
    }

    private static Object step(Object current, String segment) {
        if (current instanceof Map<?, ?> map) {
            if (!map.containsKey(segment)) {
                return MISSING;
            }
            return map.get(segment);
        }
        var numeric = isNumeric(segment);
        if (numeric) {
            try {
                return index(current, Integer.parseInt(segment));
            } catch (NumberFormatException e) {
                return MISSING;
            }
        }
        return MISSING;
    }

    private static Object index(Object current, int index) {
        if (index < 0) {
            return MISSING;
        }
        if (current instanceof List<?> list) {
            return index < list.size() ? list.get(index) : MISSING;
        }
        if (current instanceof Object[] array) {
            return index < array.length ? array[index] : MISSING;
        }
        return MISSING;
    }

    private static boolean isNumeric(String value) {
        if (value.isEmpty()) {
            return false;
        }
        for (var i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether the path resolves to a present (non-{@code null}) value.
     */
    public static boolean present(Object root, String path) {
        return navigate(root, path) != null;
    }

    /**
     * The size of the collection/map at the path, or {@code -1} when the
     * path does not resolve to a sized value.
     */
    public static int sizeOf(Object root, String path) {
        var value = navigate(root, path);
        if (value instanceof Collection<?> collection) {
            return collection.size();
        }
        if (value instanceof Map<?, ?> map) {
            return map.size();
        }
        if (value instanceof Object[] array) {
            return array.length;
        }
        return -1;
    }

    /**
     * Recursive human-readable diff between two prop trees, one line per
     * divergence ({@code path: expected <x> but was <y>}, plus missing/extra
     * markers). Used by {@code dumpDiff} failure output.
     *
     * @param expected the expected tree
     * @param actual   the actual tree
     * @return the diff lines, empty when equal
     */
    public static List<String> diff(Object expected, Object actual) {
        var lines = new ArrayList<String>();
        diffInto("", expected, actual, lines);
        return Collections.unmodifiableList(lines);
    }

    @SuppressWarnings("unchecked")
    private static void diffInto(String path, Object expected, Object actual, List<String> lines) {
        if (Objects.equals(expected, actual)) {
            return;
        }
        var label = path.isEmpty() ? "<root>" : path;
        if (expected instanceof Map<?, ?> expectedMap && actual instanceof Map<?, ?> actualMap) {
            for (var key : ((Map<Object, Object>) expectedMap).keySet()) {
                var child = path.isEmpty() ? String.valueOf(key) : path + "." + key;
                if (!((Map<?, ?>) actualMap).containsKey(key)) {
                    lines.add(child + ": missing in actual");
                } else {
                    diffInto(child, ((Map<?, ?>) expectedMap).get(key),
                        ((Map<?, ?>) actualMap).get(key), lines);
                }
            }
            for (var key : ((Map<?, ?>) actualMap).keySet()) {
                if (!((Map<?, ?>) expectedMap).containsKey(key)) {
                    var child = path.isEmpty() ? String.valueOf(key) : path + "." + key;
                    lines.add(child + ": unexpected in actual: <"
                        + preview(((Map<?, ?>) actualMap).get(key)) + ">");
                }
            }
            return;
        }
        if (expected instanceof List<?> expectedList && actual instanceof List<?> actualList) {
            if (expectedList.size() != actualList.size()) {
                lines.add(label + ": expected size " + expectedList.size()
                    + " but was " + actualList.size());
            }
            var common = Math.min(expectedList.size(), actualList.size());
            for (var i = 0; i < common; i++) {
                diffInto(label + "[" + i + "]", expectedList.get(i), actualList.get(i), lines);
            }
            return;
        }
        lines.add(label + ": expected <" + preview(expected) + "> but was <" + preview(actual) + ">");
    }

    private static String preview(Object value) {
        if (value == null) {
            return "null";
        }
        var text = String.valueOf(value);
        return text.length() <= 120 ? text : text.substring(0, 120) + "...";
    }
}
