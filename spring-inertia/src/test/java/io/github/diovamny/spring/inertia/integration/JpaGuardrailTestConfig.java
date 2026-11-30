package io.github.diovamny.spring.inertia.integration;

import jakarta.persistence.Entity;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import io.github.diovamny.inertia.core.guardrail.JpaEntityGuardrail;
import io.github.diovamny.inertia.core.guardrail.PropGuardrail;
import io.github.diovamny.spring.inertia.config.InertiaProperties;

/**
 * Forces JPA detection in tests even when no JPA provider is on the
 * spring-inertia module class-path. The mode still comes from
 * {@code inertia.guardrails.jpa.mode}, so all three behaviors are exercised
 * through the real auto-configured builder.
 */
@TestConfiguration(proxyBeanMethods = false)
public class JpaGuardrailTestConfig {

    @Bean
    @Primary
    public PropGuardrail forcedJpaGuardrail(InertiaProperties properties) {
        var jpa = properties.getGuardrails().getJpa();
        return new JpaEntityGuardrail(
            JpaEntityGuardrail.parse(jpa.getMode()),
            JpaEntityGuardrail.parseDepth(jpa.getDepth()),
            jpa.getMaxDepth(),
            jpa.getCollectionSampleLimit(),
            true);
    }

    @Entity
    public static class RawUserEntity {
        public String getName() {
            return "Ada";
        }

        public String getPasswordHash() {
            return "secret-hash";
        }
    }
}
