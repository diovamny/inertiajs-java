package io.github.diovamny.spring.inertia.internal;

import java.util.function.Supplier;

/**
 * Internal lazy optional-prop wrapper produced by {@code inertia.optional(...)}.
 *
 * <p>The supplier is <em>not</em> evaluated when this wrapper is constructed.
 * {@code PageObjectBuilder} decides from the partial-reload context whether
 * the prop is selected; on full visits and on non-matching or unselected
 * props the key is omitted without invoking the supplier. When evaluated,
 * {@code Optional.empty()} / {@code null} results are omitted from the final
 * page instead of being serialized.</p>
 *
 * @param key      the prop key (used for selection matching)
 * @param supplier lazy value producer, only invoked when the prop is included
 */
public record OptionalProp(String key, Supplier<Object> supplier) {
}
