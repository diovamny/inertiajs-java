package io.github.diovamny.inertia.core.protocol;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.diovamny.inertia.core.model.InertiaConfigurationException;
import io.github.diovamny.inertia.core.model.OnceProp;
import io.github.diovamny.inertia.core.model.PageObject;

/**
 * Unified {@code camelizeProps} transformation applied once to a final
 * {@link PageObject} (P1-5), identical for Spring MVC, Quarkus REST and
 * Quarkus Reactive.
 */
public final class CamelizeProps {

    private CamelizeProps() {
    }

    /** Camelize key: snake_case -> camelCase, matching adapter historical rules. */
    public static String toCamelCase(String key) {
        if (key == null || key.isEmpty()) return key;
        if (!key.contains("_")) return key;
        var parts = key.split("_");
        var sb = new StringBuilder(parts[0].toLowerCase(java.util.Locale.ROOT));
        for (int i = 1; i < parts.length; i++) {
            var p = parts[i];
            if (!p.isEmpty()) {
                sb.append(Character.toUpperCase(p.charAt(0)));
                sb.append(p.substring(1).toLowerCase(java.util.Locale.ROOT));
            }
        }
        return sb.toString();
    }

    /** Transform a dotted/indexed prop path segment-wise; numeric indices are preserved. */
    public static String transformPath(String path) {
        if (path == null || path.isEmpty()) return path;
        var out = new StringBuilder();
        int i = 0;
        int len = path.length();
        while (i < len) {
            char c = path.charAt(i);
            if (c == '.') { out.append(c); i++; continue; }
            if (c == '[') {
                int end = path.indexOf(']', i);
                if (end < 0) { out.append(c); i++; continue; }
                out.append(path, i, end + 1); i = end + 1; continue;
            }
            int start = i;
            while (i < len && path.charAt(i) != '.' && path.charAt(i) != '[') i++;
            var segment = path.substring(start, i);
            out.append(isDigits(segment) ? segment : toCamelCase(segment));
        }
        return out.toString();
    }

    /** Apply `camelizeProps` to a final page object. */
    public static PageObject apply(PageObject page) {
        if (page == null) return null;

        var pathMapping = new LinkedHashMap<String, String>();
        var propsIn = page.props() == null ? Map.<String, Object>of() : page.props();
        @SuppressWarnings("unchecked")
        var transformedProps = (Map<String, Object>) transformObject(propsIn, "", "", pathMapping);

        Map<String, Object> transformedFlash = null;
        if (page.flash() != null) {
            var flashMapping = new LinkedHashMap<String, String>();
            @SuppressWarnings("unchecked")
            var flash = (Map<String, Object>) transformObject(page.flash(), "", "", flashMapping);
            transformedFlash = flash;
        }

        var out = new PageObject(
            page.component(),
            copyOfNullTolerant(transformedProps),
            page.url(),
            page.version(),
            transformedFlash == null ? null : copyOfNullTolerant(transformedFlash),
            transformDeferredProps(page.deferredProps(), pathMapping),
            transformPathList(page.mergeProps(), pathMapping),
            transformPathList(page.prependProps(), pathMapping),
            transformPathList(page.deepMergeProps(), pathMapping),
            transformPathList(page.matchPropsOn(), pathMapping),
            transformOnceProps(page.onceProps(), pathMapping),
            transformKeyedMap(page.scrollProps(), pathMapping),
            transformSharedProps(page.sharedProps(), pathMapping),
            transformPathList(page.rescuedProps(), pathMapping),
            page.meta(),
            page.encryptHistory(),
            page.clearHistory(),
            page.preserveFragment(),
            page.preserveBigIntegers(),
            transformKeyedMap(page.liveProps(), pathMapping),
            transformDeferredProps(page.initialDeferredProps(), pathMapping));   // `initialDeferredProps`
        return out;
    }

    /** Transform `deferredProps` / `initialDeferredProps` shapes (`group -> [paths]`). */
    public static Map<String, List<String>> transformDeferredProps(
            Map<String, List<String>> deferredProps, Map<String, String> pathMapping) {
        if (deferredProps == null) return null;
        var result = new LinkedHashMap<String, List<String>>();
        for (var entry : deferredProps.entrySet()) {
            result.put(entry.getKey(), transformPathList(entry.getValue(), pathMapping));   // group key intact
        }
        return result;
    }

    /** Convenience overload. */
    public static Map<String, List<String>> transformDeferredProps(Map<String, List<String>> deferredProps) {
        return transformDeferredProps(deferredProps, Map.of());
    }

    public static List<String> transformPathList(List<String> paths, Map<String, String> pathMapping) {
        if (paths == null) return null;
        var result = new ArrayList<String>();
        for (var p : paths) result.add(transformMetadataPath(p, pathMapping));
        return result;
    }

    public static String transformMetadataPath(String path, Map<String, String> pathMapping) {
        if (path == null || path.isEmpty()) return path;
        if (pathMapping != null && pathMapping.containsKey(path)) return pathMapping.get(path);
        return transformPath(path);   // dotted + numeric + per-segment camelize fallback
    }

    public static <V> Map<String, V> transformKeyedMap(Map<String, V> map, Map<String, String> pathMapping) {
        if (map == null) return null;
        var result = new LinkedHashMap<String, V>();
        for (var entry : map.entrySet()) {
            var newKey = transformMetadataPath(entry.getKey(), pathMapping);
            if (result.containsKey(newKey)) throw collision(entry.getKey(), newKey, newKey);
            result.put(newKey, entry.getValue());
        }
        return result;
    }

    public static List<String> transformSharedProps(List<String> sharedProps, Map<String, String> pathMapping) {
        return transformPathList(sharedProps, pathMapping);
    }

    // ---------- recursive transformation ----------

    private static Object transformObject(Object value, String originalPath, String transformedPath,
            Map<String, String> mapping) {
        if (value instanceof Map<?, ?> map) {
            var result = new LinkedHashMap<String, Object>();
            var seen = new LinkedHashMap<String, String>();   // transformedKey -> originalKey
            for (var entry : map.entrySet()) {
                var originalKey = String.valueOf(entry.getKey());
                var transformedKey = toCamelCase(originalKey);
                if (seen.containsKey(transformedKey)) {
                    throw collision(originalKey, seen.get(transformedKey), transformedKey);
                }
                seen.put(transformedKey, originalKey);
            }
            for (var entry : map.entrySet()) {
                var originalKey = String.valueOf(entry.getKey());
                var transformedKey = toCamelCase(originalKey);
                var childOriginal = joinPath(originalPath, originalKey);
                var childTransformed = joinPath(transformedPath, transformedKey);
                mapping.put(childOriginal, childTransformed);
                result.put(transformedKey, transformObject(entry.getValue(), childOriginal, childTransformed, mapping));
            }
            return result;
        }
        if (value instanceof List<?> list) {
            var out = new ArrayList<Object>();
            for (int i = 0; i < list.size(); i++) {
                var childOriginal = joinPath(originalPath, String.valueOf(i));
                var childTransformed = joinPath(transformedPath, String.valueOf(i));
                mapping.put(childOriginal, childTransformed);
                out.add(transformObject(list.get(i), childOriginal, childTransformed, mapping));
            }
            return out;
        }
        if (value != null && value.getClass().isArray()) {
            int length = Array.getLength(value);
            var out = new ArrayList<Object>(length);
            for (int i = 0; i < length; i++) {
                var childOriginal = joinPath(originalPath, String.valueOf(i));
                var childTransformed = joinPath(transformedPath, String.valueOf(i));
                mapping.put(childOriginal, childTransformed);
                out.add(transformObject(Array.get(value, i), childOriginal, childTransformed, mapping));
            }
            return out;
        }
        return value;
    }

    private static boolean isDigits(String segment) {
        if (segment == null || segment.isEmpty()) return false;
        for (int i = 0; i < segment.length(); i++) if (!Character.isDigit(segment.charAt(i))) return false;
        return true;
    }

    private static Map<String, OnceProp> transformOnceProps(
            Map<String, OnceProp> onceProps, Map<String, String> pathMapping) {
        if (onceProps == null) return null;
        var result = new LinkedHashMap<String, OnceProp>();
        for (var entry : onceProps.entrySet()) {
            var once = entry.getValue();
            var prop = once == null || once.prop() == null
                ? null : transformMetadataPath(once.prop(), pathMapping);
            result.put(entry.getKey(), once == null ? null : new OnceProp(prop, once.expiresAt()));   // onceKey intact
        }
        return result;
    }

    private static InertiaConfigurationException collision(String originalKey, String existingKey, String transformedKey) {
        return new InertiaConfigurationException(
            "CamelizeProps key collision: `" + originalKey + "` collides with `" + existingKey
                + "`; both map to `" + transformedKey + "`. Refusing to silently overwrite.");
    }

    private static String joinPath(String prefix, String key) {
        if (prefix == null || prefix.isEmpty()) return key;
        return prefix + "." + key;
    }

    private static Map<String, Object> copyOfNullTolerant(Map<String, Object> source) {
        var copy = new LinkedHashMap<String, Object>();
        copy.putAll(source);
        return Collections.unmodifiableMap(copy);
    }
}
