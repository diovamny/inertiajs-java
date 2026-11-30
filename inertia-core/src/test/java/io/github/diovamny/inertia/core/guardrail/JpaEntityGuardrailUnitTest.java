package io.github.diovamny.inertia.core.guardrail;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.Entity;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Table;

import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.guardrail.GuardrailViolation.ViolationSeverity;
import io.github.diovamny.inertia.core.guardrail.JpaEntityGuardrail.Depth;
import io.github.diovamny.inertia.core.guardrail.JpaEntityGuardrail.Mode;

class JpaEntityGuardrailUnitTest {

    @Entity
    static class UserEntity {
        String passwordHash = "secret";
    }

    @Table(name = "audit_log")
    static class TableAnnotated {
    }

    @MappedSuperclass
    static class BaseEntity {
    }

    static class InheritsEntity extends BaseEntity {
    }

    record UserDto(Long id, String name) {
    }

    record EntityWrapper(UserEntity user) {
    }

    static class HibernateProxyLike implements org.hibernate.proxy.HibernateProxy {
    }

    static class LazyCollection implements org.hibernate.collection.spi.PersistentCollection {
        private boolean initialized;
        int iteratorCalls;

        LazyCollection(boolean initialized) {
            this.initialized = initialized;
        }

        @Override
        public boolean wasInitialized() {
            return initialized;
        }

        public java.util.Iterator<Object> iterator() {
            iteratorCalls++;
            return List.<Object>of(new UserEntity()).iterator();
        }
    }

    private final JpaEntityGuardrail warn = new JpaEntityGuardrail(Mode.WARN, true);
    private final JpaEntityGuardrail error = new JpaEntityGuardrail(Mode.ERROR, true);
    private final JpaEntityGuardrail recursive =
        new JpaEntityGuardrail(Mode.WARN, Depth.RECURSIVE, 5, 5, true);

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
    void samplesOnlyFirstCollectionElementInShallowMode() {
        var violations = warn.inspect("Users/Index",
            Map.of("users", List.of(new UserDto(1L, "Ada"), new UserEntity())));

        assertThat(violations).isEmpty();
    }

    @Test
    void detectsEntityInObjectArray() {
        assertThat(warn.inspect("Users/Index", Map.of("users", new Object[] { new UserEntity() })))
            .hasSize(1);
    }

    @Test
    void ignoresSafePropsAndEmptyCollections() {
        assertThat(warn.inspect("Users/Index", Map.of("user", new UserDto(1L, "Ada")))).isEmpty();
        assertThat(warn.inspect("Users/Index", Map.of("users", List.of()))).isEmpty();
        var withNull = new HashMap<String, Object>();
        withNull.put("missing", null);
        assertThat(warn.inspect("Users/Index", withNull)).isEmpty();
        assertThat(warn.inspect("Users/Index", null)).isEmpty();
    }

    @Test
    void errorModeReportsErrorSeverity() {
        assertThat(error.inspect("Users/Index", Map.of("users", new UserEntity())))
            .singleElement()
            .extracting(GuardrailViolation::severity)
            .isEqualTo(ViolationSeverity.ERROR);
    }

    @Test
    void disabledModeSkipsChecksEntirely() {
        var disabled = new JpaEntityGuardrail(Mode.DISABLED, Depth.RECURSIVE, 5, 5, true);
        assertThat(disabled.inspect("Users/Index", Map.of("users", new UserEntity()))).isEmpty();
    }

    @Test
    void parsesConfiguredModesAndDepths() {
        assertThat(JpaEntityGuardrail.parse("warn")).isEqualTo(Mode.WARN);
        assertThat(JpaEntityGuardrail.parse("ERROR")).isEqualTo(Mode.ERROR);
        assertThat(JpaEntityGuardrail.parse("disabled")).isEqualTo(Mode.DISABLED);
        assertThat(JpaEntityGuardrail.parse(null)).isEqualTo(Mode.WARN);
        assertThat(JpaEntityGuardrail.parseDepth("recursive")).isEqualTo(Depth.RECURSIVE);
        assertThat(JpaEntityGuardrail.parseDepth("shallow")).isEqualTo(Depth.SHALLOW);
        assertThat(JpaEntityGuardrail.parseDepth(null)).isEqualTo(Depth.SHALLOW);
    }

    @Test
    void detectsEntityInNestedMapOnlyInRecursiveMode() {
        var props = Map.<String, Object>of("user", Map.of("profile", new UserEntity()));

        assertThat(warn.inspect("Users/Index", props)).isEmpty();
        assertThat(recursive.inspect("Users/Index", props))
            .singleElement()
            .extracting(GuardrailViolation::propKey)
            .isEqualTo("user.profile");
    }

    @Test
    void detectsEntityAtNonZeroCollectionIndexInRecursiveMode() {
        var props = Map.<String, Object>of("users", List.of(new UserDto(1L, "Ada"), new UserEntity()));

        assertThat(warn.inspect("Users/Index", props)).isEmpty();
        assertThat(recursive.inspect("Users/Index", props))
            .singleElement()
            .extracting(GuardrailViolation::propKey)
            .isEqualTo("users[1]");
    }

    @Test
    void rejectsUninitializedLazyCollectionWithoutIterating() {
        var lazy = new LazyCollection(false);
        var violations = recursive.inspect("Users/Index", Map.of("orders", lazy));

        assertThat(violations).singleElement().satisfies(v -> {
            assertThat(v.message()).contains("uninitialized Hibernate PersistentCollection");
            assertThat(v.severity()).isEqualTo(ViolationSeverity.WARN);
        });
        assertThat(lazy.iteratorCalls).isZero();
    }

    @Test
    void toleratesCyclicObjectGraphs() {
        var cyclic = new HashMap<String, Object>();
        cyclic.put("self", cyclic);

        assertThat(recursive.inspect("Users/Index", Map.of("graph", cyclic))).isEmpty();
    }

    @Test
    void recognizesCanonicalAnnotationsAndHierarchy() {
        assertThat(recursive.inspect("Users/Index", Map.of("a", new TableAnnotated()))).hasSize(1);
        assertThat(recursive.inspect("Users/Index", Map.of("a", new InheritsEntity()))).hasSize(1);
    }

    @Test
    void recognizesHibernateProxyByInterface() {
        assertThat(warn.inspect("Users/Index", Map.of("a", new HibernateProxyLike()))).hasSize(1);
    }

    @Test
    void inspectsRecordComponentsInRecursiveMode() {
        var props = Map.<String, Object>of("wrapper", new EntityWrapper(new UserEntity()));

        assertThat(warn.inspect("Users/Index", props)).isEmpty();
        assertThat(recursive.inspect("Users/Index", props))
            .singleElement()
            .extracting(GuardrailViolation::propKey)
            .isEqualTo("wrapper.user");
    }

    @Test
    void maxDepthBoundsTheTraversal() {
        var bounded = new JpaEntityGuardrail(Mode.WARN, Depth.RECURSIVE, 1, 5, true);
        var props = Map.<String, Object>of("a", Map.of("b", new UserEntity()));

        assertThat(bounded.inspect("Users/Index", props)).isEmpty();
    }

    @Test
    void collectionSampleLimitApplies() {
        var limited = new JpaEntityGuardrail(Mode.WARN, Depth.RECURSIVE, 5, 1, true);
        var props = Map.<String, Object>of("users", List.of(new UserDto(1L, "Ada"), new UserEntity()));

        assertThat(limited.inspect("Users/Index", props)).isEmpty();
    }

    @Test
    void preservesInsertionOrderOfViolations() {
        var props = new ArrayList<Map.Entry<String, Object>>();
        props.add(Map.entry("first", new UserEntity()));
        props.add(Map.entry("second", new UserEntity()));
        var map = new java.util.LinkedHashMap<String, Object>();
        for (var entry : props) {
            map.put(entry.getKey(), entry.getValue());
        }

        assertThat(recursive.inspect("Users/Index", map))
            .extracting(GuardrailViolation::propKey)
            .containsExactly("first", "second");
    }
}
