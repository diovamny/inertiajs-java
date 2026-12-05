package io.github.diovamny.inertia.core.guardrail;

import java.lang.reflect.Array;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Detects JPA entities, Hibernate proxies and uninitialized lazy collections in
 * Inertia props before the page object is serialized.
 *
 * <p>The guardrail is deliberately diagnostic: it never removes or rewrites a
 * prop. In {@link Depth#SHALLOW} mode it checks the top-level map and samples
 * the first element of each collection, preserving the original O(K) cost. In
 * {@link Depth#RECURSIVE} it walks nested maps, arrays, collections and record
 * components with bounded depth, identity-based cycle detection and an
 * explicit per-collection sample limit.</p>
 *
 * <p>All JPA/Hibernate type resolution is conditional through
 * {@link Class#forName}; {@code inertia-core} has no dependency on either
 * library.</p>
 */
public class JpaEntityGuardrail implements PropGuardrail {

    /** Runtime behavior of the guardrail. */
    public enum Mode {
        WARN,
        ERROR,
        DISABLED
    }

    /** How deep the prop graph is inspected. */
    public enum Depth {
        SHALLOW,
        RECURSIVE
    }

    /** Stable diagnostic code emitted for every JPA finding. */
    public static final String CODE = "INERTIA-JPA-001";

    private static final Set<String> JPA_ANNOTATIONS = Set.of(
        "jakarta.persistence.Entity",
        "javax.persistence.Entity",
        "jakarta.persistence.Table",
        "javax.persistence.Table",
        "jakarta.persistence.MappedSuperclass",
        "javax.persistence.MappedSuperclass",
        "jakarta.persistence.Embeddable",
        "javax.persistence.Embeddable");

    private static final String REMEDIATION =
        "Do not expose JPA entities directly in Inertia props. Map to a Java "
        + "record, a Spring Data projection, a Panache projection, or a DTO "
        + "implementing ProvidesInertiaProperties.";

    private static final Class<?> HIBERNATE_PROXY_CLASS =
        loadClass("org.hibernate.proxy.HibernateProxy");
    private static final Class<?> PERSISTENT_COLLECTION_CLASS =
        loadClass("org.hibernate.collection.spi.PersistentCollection");

    private final Mode mode;
    private final Depth depth;
    private final int maxDepth;
    private final int collectionSampleLimit;
    private final boolean detectionEnabled;

    /** Create a guardrail using conditional class-path detection. */
    public JpaEntityGuardrail(Mode mode) {
        this(mode, Depth.SHALLOW, 5, 5, jpaOrHibernatePresent());
    }

    /** Advanced/testing constructor: force or suppress detection explicitly. */
    public JpaEntityGuardrail(Mode mode, boolean detectionEnabled) {
        this(mode, Depth.SHALLOW, 5, 5, detectionEnabled);
    }

    /** Full configuration constructor. */
    public JpaEntityGuardrail(Mode mode, Depth depth, int maxDepth,
            int collectionSampleLimit, boolean detectionEnabled) {
        this.mode = mode != null ? mode : Mode.WARN;
        this.depth = depth != null ? depth : Depth.SHALLOW;
        this.maxDepth = maxDepth >= 1 ? maxDepth : 5;
        this.collectionSampleLimit = collectionSampleLimit >= 1 ? collectionSampleLimit : 5;
        this.detectionEnabled = detectionEnabled;
    }

    /** Whether JPA or Hibernate classes are visible on the current class-path. */
    public static boolean isJpaPresent() {
        return jpaOrHibernatePresent();
    }

    /** Parse a configured mode, defaulting to {@link Mode#WARN}. */
    public static Mode parse(String mode) {
        if ("error".equalsIgnoreCase(mode)) {
            return Mode.ERROR;
        }
        if ("disabled".equalsIgnoreCase(mode)) {
            return Mode.DISABLED;
        }
        return Mode.WARN;
    }

    /** Parse a configured depth, defaulting to {@link Depth#SHALLOW}. */
    public static Depth parseDepth(String value) {
        return "recursive".equalsIgnoreCase(value) ? Depth.RECURSIVE : Depth.SHALLOW;
    }

    @Override
    public List<GuardrailViolation> inspect(String component, Map<String, Object> props) {
        if (mode == Mode.DISABLED || !detectionEnabled || props == null || props.isEmpty()) {
            return List.of();
        }
        var violations = new java.util.ArrayList<GuardrailViolation>();
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Map.Entry<String, Object> entry : props.entrySet()) {
            inspectRecursive(entry.getKey(), entry.getValue(), 1, component, violations, visited);
        }
        return List.copyOf(violations);
    }

    private void inspectRecursive(String path, Object value, int currentDepth, String component,
            List<GuardrailViolation> violations, Set<Object> visited) {
        if (value == null || currentDepth > maxDepth) {
            return;
        }
        if (!isPrimitiveOrWrapper(value.getClass()) && !visited.add(value)) {
            return;
        }

        var clazz = value.getClass();
        if (isJpaEntity(clazz) || isHibernateProxy(value)) {
            violations.add(violation(path, clazz.getName(), component,
                "Prop '" + path + "' in component '" + componentName(component)
                    + "' contains a JPA entity/proxy: " + clazz.getName()));
            return;
        }

        // Uninitialized Hibernate collections must never be iterated: doing so
        // triggers N+1 queries or LazyInitializationException.
        if (isUninitializedHibernateCollection(value)) {
            violations.add(violation(path, clazz.getName(), component,
                "Prop '" + path + "' in component '" + componentName(component)
                    + "' contains an uninitialized Hibernate PersistentCollection. "
                    + "Serializing it will trigger silent N+1 queries or throw "
                    + "LazyInitializationException."));
            return;
        }

        if (value instanceof Map<?, ?> map) {
            if (depth == Depth.SHALLOW) {
                return;
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                inspectRecursive(path + "." + entry.getKey(), entry.getValue(),
                    currentDepth + 1, component, violations, visited);
            }
            return;
        }

        if (value instanceof Iterable<?> iterable) {
            int limit = depth == Depth.SHALLOW ? 1 : collectionSampleLimit;
            int index = 0;
            for (Object item : iterable) {
                if (index >= limit) {
                    break;
                }
                inspectRecursive(path + "[" + index + "]", item, currentDepth + 1,
                    component, violations, visited);
                index++;
            }
            return;
        }

        if (clazz.isArray()) {
            int length = Array.getLength(value);
            int limit = depth == Depth.SHALLOW ? Math.min(1, length) : Math.min(collectionSampleLimit, length);
            for (int i = 0; i < limit; i++) {
                inspectRecursive(path + "[" + i + "]", Array.get(value, i), currentDepth + 1,
                    component, violations, visited);
            }
            return;
        }

        if (depth == Depth.RECURSIVE && clazz.isRecord()) {
            for (var recordComponent : clazz.getRecordComponents()) {
                try {
                    var recordValue = recordComponent.getAccessor().invoke(value);
                    inspectRecursive(path + "." + recordComponent.getName(), recordValue,
                        currentDepth + 1, component, violations, visited);
                } catch (Throwable ignored) {
                    // Restricted class-loader or inaccessible accessor: skip.
                }
            }
        }
    }

    private GuardrailViolation violation(String path, String className, String component,
            String message) {
        return new GuardrailViolation(
            path,
            className,
            mode == Mode.ERROR
                ? GuardrailViolation.ViolationSeverity.ERROR
                : GuardrailViolation.ViolationSeverity.WARN,
            CODE,
            message,
            REMEDIATION);
    }

    private static String componentName(String component) {
        return component != null ? component : "unknown";
    }

    private static boolean isJpaEntity(Class<?> clazz) {
        if (clazz == null || clazz == Object.class || clazz.isPrimitive()) {
            return false;
        }
        var current = clazz;
        while (current != null && current != Object.class) {
            try {
                for (var annotation : current.getAnnotations()) {
                    if (JPA_ANNOTATIONS.contains(annotation.annotationType().getName())) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {
                // Restricted class-loader: keep inspecting the hierarchy.
            }
            current = current.getSuperclass();
        }
        return false;
    }

    private static boolean isHibernateProxy(Object value) {
        if (HIBERNATE_PROXY_CLASS != null && HIBERNATE_PROXY_CLASS.isInstance(value)) {
            return true;
        }
        var name = value.getClass().getName();
        return name.contains("$$HibernateProxy") || name.contains("HibernateProxy$");
    }

    private static boolean isUninitializedHibernateCollection(Object value) {
        if (PERSISTENT_COLLECTION_CLASS == null || !PERSISTENT_COLLECTION_CLASS.isInstance(value)) {
            return false;
        }
        try {
            return Boolean.FALSE.equals(value.getClass().getMethod("wasInitialized").invoke(value));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isPrimitiveOrWrapper(Class<?> clazz) {
        return clazz.isPrimitive() || clazz.getName().startsWith("java.lang.")
            || clazz.isEnum();
    }

    private static Class<?> loadClass(String name) {
        try {
            return Class.forName(name, false, JpaEntityGuardrail.class.getClassLoader());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean jpaOrHibernatePresent() {
        return isClassPresent("jakarta.persistence.Entity")
            || isClassPresent("javax.persistence.Entity")
            || HIBERNATE_PROXY_CLASS != null
            || PERSISTENT_COLLECTION_CLASS != null;
    }

    private static boolean isClassPresent(String className) {
        return loadClass(className) != null;
    }
}
