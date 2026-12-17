package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;

import io.github.diovamny.inertia.core.model.InertiaConfigurationException;
import org.junit.jupiter.api.Test;

class PropPathMapperTest {

    @Test
    void translatesDeclaredPathsSegmentWisePreservingNumericIndices() {
        var mapper = PropPathMapper.fromDeclarations(List.of(
            "sales_total", "line_items", "line_items.unit_price"), true);

        assertThat(mapper.toInternal("salesTotal")).isEqualTo("sales_total");
        assertThat(mapper.toInternal("lineItems.0.unitPrice")).isEqualTo("line_items.0.unit_price");
        assertThat(mapper.toPublic("line_items.0.unit_price")).isEqualTo("lineItems.0.unitPrice");
    }

    @Test
    void doesNotGuessAliasesThatWereNeverDeclared() {
        var mapper = PropPathMapper.fromDeclarations(List.of("sales_total"), true);

        assertThat(mapper.toInternal("otherTotal")).isEqualTo("otherTotal");
    }

    @Test
    void identityMapperLeavesPathsUntouched() {
        var mapper = PropPathMapper.fromDeclarations(List.of("sales_total"), false);

        assertThat(mapper.isIdentity()).isTrue();
        assertThat(mapper.toInternal("salesTotal")).isEqualTo("salesTotal");
        assertThat(mapper.toPublic("sales_total")).isEqualTo("sales_total");
    }

    @Test
    void collisionBetweenDeclarationsFailsEarlyWithBothPaths() {
        assertThatThrownBy(() -> PropPathMapper.fromDeclarations(
            List.of("sales_total", "salesTotal"), true))
            .isInstanceOf(InertiaConfigurationException.class)
            .hasMessageContaining("sales_total")
            .hasMessageContaining("salesTotal");
    }

    @Test
    void translatesSelectionSets() {
        var mapper = PropPathMapper.fromDeclarations(List.of("line_items.unit_price"), true);

        assertThat(mapper.toInternal(Set.of("lineItems.0.unitPrice")))
            .containsExactly("line_items.0.unit_price");
    }
}
