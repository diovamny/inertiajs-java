package io.github.diovamny.inertia.core.guardrail;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Detects JPA entities and Hibernate proxies passed directly as Inertia props.
 *
 * <p>The inspection is strictly shallow: it checks the top-level props map and
 * samples only the first element of a collection or array, so no lazy
 * collection is drained and no N+1 cascade is triggered by the guardrail
 * itself. When {@link Mode#DISABLED} is selected — the production default —
 * {@link #inspect(String, Map)} is a single boolean comparison.</p>
 *
 * <p>This class has no dependency on JPA or Hibernate. Their presence is
 * resolved conditionally through {@link Class#forName}, so applications using
 * JDBC, jOOQ, MongoDB or R2DBC pay nothing.</p>
 */
public class JpaEntityGuardrail implements PropGuardrail {

    /** Runtime behavior of the guardrail. */
    public enum Mode {
        WARN,
        ERROR,
        DISABLED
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

    /** Stable diagnostic code emitted for every JPA entity/proxy finding. */
    public static final String CODE = "INERTIA-JPA-001";

    private static final String REMEDIATION =
        "Do not expose JPA entities directly in Inertia props. Map to a Java "
        + "record, a Spring Data projection, a Panache projection, or a DTO "
        + "implementing ProvidesInertiaProperties.";

    private final Mode mode;
    private final boolean detectionEnabled;

    /** Create a guardrail using conditional class-path detection. */
    public JpaEntityGuardrail(Mode mode) {
        this(mode, jpaOrHibernatePresent());
    }

    /**
     * Advanced/testing constructor: force or suppress detection explicitly.
     * Production code should use {@link #JpaEntityGuardrail(Mode)}.
     */
    public JpaEntityGuardrail(Mode mode, boolean detectionEnabled) {
        this.mode = mode != null ? mode : Mode.WARN;
        this.detectionEnabled = detectionEnabled;
    }

    @Override
    public List<GuardrailViolation> inspect(String component, Map<String, Object> props) {
        if (mode == Mode.DISABLED || !detectionEnabled || props == null || props.isEmpty()) {
            return List.of();
        }

        List<GuardrailViolation> violations = new ArrayList<>();
        for (Map.Entry<String, Object> entry : props.entrySet()) {
            Class<?> sampled = sampleJpaClass(entry.getValue());
            if (sampled == null) {
                continue;
            }
            violations.add(new GuardrailViolation(
                entry.getKey(),
                sampled.getName(),
                mode == Mode.ERROR
                    ? GuardrailViolation.ViolationSeverity.ERROR
                    : GuardrailViolation.ViolationSeverity.WARN,
                CODE,
                "Prop '" + entry.getKey() + "' in component '"
                    + (component != null ? component : "unknown")
                    + "' contains a JPA entity/proxy: " + sampled.getName(),
                REMEDIATION));
        }
        return List.copyOf(violations);
    }

    private Class<?> sampleJpaClass(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Iterable<?> iterable) {
            Iterator<?> it = iterable.iterator();
            return it.hasNext() ? sampleJpaClass(it.next()) : null;
        }
        Class<?> clazz = value.getClass();
        if (clazz.isArray()) {
            int length = Array.getLength(value);
            return length > 0 ? sampleJpaClass(Array.get(value, 0)) : null;
        }
        return isJpaEntity(clazz) || isHibernateProxy(value) ? clazz : null;
    }

    private static boolean isJpaEntity(Class<?> clazz) {
        try {
            for (var annotation : clazz.getAnnotations()) {
                if ("Entity".equals(annotation.annotationType().getSimpleName())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            // A proxy class may throw on reflection; treat it as clean here.
        }
        return false;
    }

    private static boolean isHibernateProxy(Object value) {
        String name = value.getClass().getName();
        return name.contains("HibernateProxy") || name.contains("ByteBuddyInterceptor");
    }

    private static boolean jpaOrHibernatePresent() {
        return isClassPresent("jakarta.persistence.Entity")
            || isClassPresent("javax.persistence.Entity")
            || isClassPresent("org.hibernate.proxy.HibernateProxy");
    }

    private static boolean isClassPresent(String className) {
        try {
            Class.forName(className, false, JpaEntityGuardrail.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
