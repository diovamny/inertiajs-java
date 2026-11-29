package io.github.diovamny.inertia.core.guardrail;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.guardrail.GuardrailViolation.ViolationSeverity;
import io.github.diovamny.inertia.core.guardrail.JpaEntityGuardrail.Mode;

class JpaEntityGuardrailUnitTest {

    /** Test-only stand-in for jakarta.persistence.Entity (same simple name). */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface Entity {
    }

    @Entity
    static class UserEntity {
        String passwordHash = "secret";
    }

    record UserDto(Long id, String name) {
    }

    private final JpaEntityGuardrail warn = new JpaEntityGuardrail(Mode.WARN, true);
    private final JpaEntityGuardrail error = new JpaEntityGuardrail(Mode.ERROR, true);

    @Test
    void detectsEntityPassedDirectly() {
        var violations = warn.inspect("Users/Index", Map.of("users", new UserEntity()));

        assertThat(violations).singleElement().satisfies(v -> {
            assertThat(v.propKey()).isEqualTo("users");
            assertThat(v.code()).isEqualTo(JpaEntityGuardrail.CODE);
            assertThat(v.severity()).isEqualTo(ViolationSeverity.WARN);
            assertThat(v.targetClassName()).contains("UserEntity");
            assertThat(v.remediationAdvice()).contains("record");
        });
    }

    @Test
    void samplesOnlyFirstCollectionElement() {
        var violations = warn.inspect("Users/Index",
            Map.of("users", List.of(new UserEntity(), new UserEntity())));

        assertThat(violations).hasSize(1);
        assertThat(violations.get(0).propKey()).isEqualTo("users");
    }

    @Test
    void detectsEntityInObjectArray() {
        var violations = warn.inspect("Users/Index",
            Map.of("users", new Object[] { new UserEntity() }));

        assertThat(violations).hasSize(1);
    }

    @Test
    void ignoresSafePropsAndEmptyCollections() {
        assertThat(warn.inspect("Users/Index", Map.of("user", new UserDto(1L, "Ada")))).isEmpty();
        assertThat(warn.inspect("Users/Index", Map.of("users", List.of()))).isEmpty();
        var withNull = new java.util.HashMap<String, Object>();
        withNull.put("missing", null);
        assertThat(warn.inspect("Users/Index", withNull)).isEmpty();
        assertThat(warn.inspect("Users/Index", null)).isEmpty();
    }

    @Test
    void errorModeReportsErrorSeverity() {
        var violations = error.inspect("Users/Index", Map.of("users", new UserEntity()));

        assertThat(violations).singleElement()
            .extracting(GuardrailViolation::severity)
            .isEqualTo(ViolationSeverity.ERROR);
    }

    @Test
    void disabledModeSkipsChecksEntirely() {
        var disabled = new JpaEntityGuardrail(Mode.DISABLED, true);

        assertThat(disabled.inspect("Users/Index", Map.of("users", new UserEntity()))).isEmpty();
    }

    @Test
    void parsesConfiguredModes() {
        assertThat(JpaEntityGuardrail.parse("warn")).isEqualTo(Mode.WARN);
        assertThat(JpaEntityGuardrail.parse("ERROR")).isEqualTo(Mode.ERROR);
        assertThat(JpaEntityGuardrail.parse("disabled")).isEqualTo(Mode.DISABLED);
        assertThat(JpaEntityGuardrail.parse(null)).isEqualTo(Mode.WARN);
    }
}
