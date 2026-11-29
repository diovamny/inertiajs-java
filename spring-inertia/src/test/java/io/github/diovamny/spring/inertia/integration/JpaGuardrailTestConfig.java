package io.github.diovamny.spring.inertia.integration;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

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
        return new JpaEntityGuardrail(
            JpaEntityGuardrail.parse(properties.getGuardrails().getJpa().getMode()), true);
    }

    /** Test-only stand-in for jakarta.persistence.Entity (same simple name). */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    public @interface Entity {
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
