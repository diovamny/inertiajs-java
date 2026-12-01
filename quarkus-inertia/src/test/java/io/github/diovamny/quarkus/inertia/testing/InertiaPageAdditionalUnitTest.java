package io.github.diovamny.quarkus.inertia.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Pure unit coverage for the read-only Inertia page test model. */
class InertiaPageAdditionalUnitTest {

    private static final String JSON = """
        {"component":"Users/Index","url":"/users","version":"v1",
         "props":{"name":"Joe","count":2,"items":[1,2,3],"nested":{"a":1}}}
        """;

    @Test
    void parsesPageAndExposesCoreAccessors() {
        var page = InertiaPage.fromJson(JSON);
        assertThat(page.component()).isEqualTo("Users/Index");
        assertThat(page.url()).isEqualTo("/users");
        assertThat(page.version()).isEqualTo("v1");
        assertThat(page.hasProp("name")).isTrue();
        assertThat(page.prop("name")).isEqualTo("Joe");
        assertThat(page.flash("missing")).isNull();
        assertThatThrownBy(() -> InertiaPage.fromJson("{not json"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fluentAssertionsValidatePropsAndStructure() {
        var page = InertiaPage.fromJson(JSON);
        assertThat(page.assertComponent("Users/Index")).isSameAs(page);
        assertThat(page.assertUrl("/users")).isSameAs(page);
        assertThat(page.assertVersion("v1")).isSameAs(page);
        assertThat(page.assertProp("name", "Joe")).isSameAs(page);
        assertThat(page.assertPropExists("name")).isSameAs(page);
        assertThat(page.assertNoProp("absent")).isSameAs(page);
        assertThat(page.assertMissing("absent")).isSameAs(page);
        assertThat(page.assertHasProps("name", "count")).isSameAs(page);
        assertThat(page.assertHasProps(Map.of("name", "Joe"))).isSameAs(page);
        assertThat(page.assertHasExactProps(Map.of("name", "Joe", "count", 2,
            "items", List.of(1, 2, 3), "nested", Map.of("a", 1)))).isSameAs(page);
        assertThat(page.assertPropCount("items", 3)).isSameAs(page);
        assertThat(page.assertPropMap("nested", m -> assertThat(m).containsEntry("a", 1)))
            .isSameAs(page);
        assertThat(page.where("nested.a", 1)).isSameAs(page);
        assertThat(page.has("items", 3)).isSameAs(page);
        assertThat(page.assertNoDeferredProps()).isSameAs(page);
        assertThat(page.assertNoOnceProps()).isSameAs(page);
        assertThat(page.hasDeferredProps()).isFalse();
    }

    @Test
    void reloadRequiresExecutor() {
        var page = InertiaPage.fromJson(JSON).withExecutor(mock(InertiaReloadExecutor.class));
        assertThat(page).isNotNull();
        assertThatThrownBy(() -> InertiaPage.fromJson(JSON).reloadOnly("items"))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void wrapsExistingPageObject() {
        var original = InertiaPage.fromJson(JSON);
        var wrapped = InertiaPage.from(new io.github.diovamny.inertia.core.model.PageObject(
            "Users/Index", Map.of(), "/users", "v1"));
        assertThat(wrapped.component()).isEqualTo("Users/Index");
        assertThat(original.prop("count")).isEqualTo(2);
    }
}

