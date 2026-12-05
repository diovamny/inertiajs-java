package io.github.diovamny.quarkus.inertia.protocol;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;

import io.github.diovamny.inertia.core.guardrail.JpaEntityGuardrail;
import io.github.diovamny.inertia.core.guardrail.PropGuardrail;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;

/** Produces the default prop guardrail from {@code inertia.guardrails.jpa.mode}. */
@ApplicationScoped
public class GuardrailProducer {

    @Inject
    InertiaConfig config;

    @Produces
    @ApplicationScoped
    public PropGuardrail propGuardrail() {
        return new JpaEntityGuardrail(
            JpaEntityGuardrail.parse(config.jpaGuardrailMode()),
            JpaEntityGuardrail.parseDepth(config.jpaGuardrailDepth()),
            config.jpaGuardrailMaxDepth(),
            config.jpaGuardrailCollectionSampleLimit(),
            JpaEntityGuardrail.isJpaPresent());
    }
}
