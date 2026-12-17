package io.github.diovamny.inertia.core.protocol;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import io.github.diovamny.inertia.core.model.InertiaConfigurationException;

/**
 * Per-request, declaration-driven alias table between internal prop paths
 * (snake_case) and public prop paths (camelCase).
 *
 * <p>When {@code camelizeProps} is enabled the client sends public paths in
 * {@code only}, {@code except}, {@code reset} and once-prop headers. Those
 * paths must be translated to internal paths <em>before</em> any provider is
 * resolved (H05). The alias table is built from declarations, so an unknown
 * segment is never guessed by reverse camelization (H09).</p>
 */
public final class PropPathMapper {

    private final boolean identity;
    private final Map<String, String> publicToInternal;
    private final Map<String, String> internalToPublic;

    private PropPathMapper(boolean identity, Map<String, String> publicToInternal,
            Map<String, String> internalToPublic) {
        this.identity = identity;
        this.publicToInternal = publicToInternal;
        this.internalToPublic = internalToPublic;
    }

    /** Mapper that leaves every path untouched (camelize disabled). */
    public static PropPathMapper identity() {
        return new PropPathMapper(true, Map.of(), Map.of());
    }

    /**
     * Build a mapper from declared internal paths. Each segment of the
     * declared path is paired with its camelized public form.
     *
     * @param declarations internal prop paths / opaque names
     * @param camelize     whether camelizeProps is enabled
     * @return the mapper
     */
    public static PropPathMapper fromDeclarations(Collection<String> declarations, boolean camelize) {
        if (!camelize || declarations == null || declarations.isEmpty()) {
            return identity();
        }
        var toInternal = new LinkedHashMap<String, String>();
        var toPublic = new LinkedHashMap<String, String>();
        var canonicalOwners = new LinkedHashMap<String, String>();
        for (var declared : declarations) {
            if (declared == null || declared.isBlank()) {
                continue;
            }
            // Pre-flight collision: `sales_total` and `salesTotal` both
            // declare the same public root, even though the latter needs no
            // alias. Detect it before any provider runs (H05.1/H05.3).
            var canonical = CamelizeProps.toCamelCase(declared);
            var owner = canonicalOwners.putIfAbsent(canonical, declared);
            if (owner != null && !owner.equals(declared)) {
                throw new InertiaConfigurationException(
                    "CamelizeProps key collision: `" + declared + "` collides with `"
                        + owner + "`; both map to `" + canonical + "`.");
            }
            var publicPath = CamelizeProps.transformPath(declared);
            var internalSegments = segments(declared);
            var publicSegments = segments(publicPath);
            if (internalSegments.size() != publicSegments.size()) {
                continue;
            }
            for (int i = 0; i < internalSegments.size(); i++) {
                var internal = internalSegments.get(i);
                var external = publicSegments.get(i);
                if (isIndex(internal) || internal.equals(external)) {
                    continue;
                }
                var previous = toInternal.putIfAbsent(external, internal);
                if (previous != null && !previous.equals(internal)) {
                    throw new InertiaConfigurationException(
                        "CamelizeProps key collision: `" + internal + "` and `" + previous
                            + "` both map to public segment `" + external + "` (path: " + declared + ").");
                }
                toPublic.putIfAbsent(internal, external);
            }
        }
        return new PropPathMapper(false,
            java.util.Collections.unmodifiableMap(toInternal),
            java.util.Collections.unmodifiableMap(toPublic));
    }

    public boolean isIdentity() {
        return identity;
    }

    /** Translate a single public selection path into its internal form. */
    public String toInternal(String publicPath) {
        if (identity || publicPath == null || publicPath.isEmpty()) {
            return publicPath;
        }
        var normalized = publicPath.replace('[', '.').replace("]", "");
        var out = new StringBuilder();
        var parts = normalized.split("\\.", -1);
        for (int i = 0; i < parts.length; i++) {
            var part = parts[i];
            if (i > 0) {
                out.append('.');
            }
            if (isIndex(part)) {
                out.append(part);
            } else {
                out.append(publicToInternal.getOrDefault(part, part));
            }
        }
        return out.toString();
    }

    /** Translate a set of public selection paths into internal paths. */
    public Set<String> toInternal(Collection<String> publicPaths) {
        if (identity || publicPaths == null || publicPaths.isEmpty()) {
            return publicPaths == null ? Set.of() : new LinkedHashSet<>(publicPaths);
        }
        var result = new LinkedHashSet<String>();
        for (var path : publicPaths) {
            result.add(toInternal(path));
        }
        return result;
    }

    /** Translate a single internal path into its public form. */
    public String toPublic(String internalPath) {
        if (identity || internalPath == null || internalPath.isEmpty()) {
            return internalPath;
        }
        var normalized = internalPath.replace('[', '.').replace("]", "");
        var out = new StringBuilder();
        var parts = normalized.split("\\.", -1);
        for (int i = 0; i < parts.length; i++) {
            var part = parts[i];
            if (i > 0) {
                out.append('.');
            }
            if (isIndex(part)) {
                out.append(part);
            } else {
                out.append(internalToPublic.getOrDefault(part, part));
            }
        }
        return out.toString();
    }

    private static java.util.List<String> segments(String path) {
        var normalized = path.replace('[', '.').replace("]", "");
        return java.util.Arrays.asList(normalized.split("\\.", -1));
    }

    private static boolean isIndex(String segment) {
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
