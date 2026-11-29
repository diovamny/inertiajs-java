package io.github.diovamny.inertia.core.guardrail;

import java.util.List;
import java.util.Map;

/**
 * Optional inspection hook applied to resolved Inertia props before the page
 * object is assembled. Implementations must be cheap and must never mutate or
 * filter the props: the adapter reports violations, it does not silently hide
 * developer data.
 */
@FunctionalInterface
public interface PropGuardrail {

    /**
     * Inspect the top-level props of a page.
     *
     * @param component target component name, may be {@code null}
     * @param props resolved props map, may be {@code null}
     * @return detected violations, or an empty list when clean
     */
    List<GuardrailViolation> inspect(String component, Map<String, Object> props);
}
