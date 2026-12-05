package io.github.diovamny.quarkus.inertia.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * Covers the remaining InertiaPage branches and fluent assertions so PIT
 * exercises the read model without the Quarkus classloader.
 */
class InertiaPageCoverageUnitTest {

    private static final String PAGE = """
        {
          "component": "Persons/Index",
          "props": {
            "persons": [{"id": 1, "name": "Alice"}],
            "total": 10,
            "settings": {"theme": "dark"},
            "array": [1, 2, 3],
            "flashMessage": "saved",
            "nullProp": null
          },
          "url": "/persons",
          "version": "1.0.0",
          "flash": {"success": "ok", "count": 3},
          "deferredProps": {"default": ["analytics"], "slow": ["statistics"]},
          "mergeProps": ["persons.data"],
          "prependProps": ["logs.data"],
          "deepMergeProps": ["settings.flags"],
          "matchPropsOn": ["persons.id"],
          "onceProps": {"flash": {"prop": "flash", "expiresAt": 123}},
          "scrollProps": {"persons": {"data": [1, 2], "pageName": "persons_page"}},
          "sharedProps": ["auth"],
          "rescuedProps": ["expensiveData"],
          "meta": {"title": "Persons"},
          "encryptHistory": true,
          "clearHistory": true,
          "preserveFragment": true
        }
        """;

    private static final String BARE = """
        {"component":"Bare","props":{"value":1},"url":"/bare","version":"1"}
        """;

    private static InertiaPage page() {
        return InertiaPage.fromJson(PAGE);
    }

    private static InertiaPage reloadable() {
        var full = InertiaPage.fromJson("""
            {
              "component": "Persons/Index",
              "props": {
                "persons": [{"id": 1, "name": "Alice"}],
                "total": 10,
                "analytics": [1, 2],
                "statistics": [3, 4]
              },
              "url": "/persons",
              "version": "1.0.0",
              "deferredProps": {"default": ["analytics"], "admin": ["statistics"]}
            }
            """);
        return full.withExecutor((url, component, version, only, except) -> {
            var props = new java.util.LinkedHashMap<>(full.props());
            if (only != null && !only.isEmpty()) {
                props.keySet().retainAll(only);
            }
            if (except != null && !except.isEmpty()) {
                props.keySet().removeAll(except);
            }
            return InertiaPage.from(full.toPageObject().withProps(props));
        });
    }

    @Test
    void reloadOverloadsAndCallbacksAreExercised() {
        assertThat(reloadable().reloadOnly(List.of("persons")).hasProp("persons")).isTrue();
        assertThat(reloadable().reloadOnly(List.of("persons"), p -> p.assertPropExists("persons")))
            .isNotNull();
        assertThat(reloadable().reloadOnly((String[]) null).hasProp("persons")).isTrue();

        assertThat(reloadable().reloadExcept(List.of("total")).hasProp("persons")).isTrue();
        assertThat(reloadable().reloadExcept(List.of("total"), p -> { })).isNotNull();
        assertThat(reloadable().reloadExcept((String[]) null).hasProp("persons")).isTrue();
    }

    @Test
    void deferredPropOverloadsCoverGroupsAndErrors() {
        assertThat(reloadable().loadDeferredProps().hasProp("analytics")).isTrue();
        assertThat(reloadable().loadDeferredProps(p -> p.assertComponent("Persons/Index")))
            .isNotNull();
        assertThat(reloadable().loadDeferredProps("default").hasProp("analytics")).isTrue();
        assertThat(reloadable().loadDeferredProps("default", p -> p.assertPropCount("analytics", 2)))
            .isNotNull();

        assertThatThrownBy(() -> reloadable().loadDeferredProps("missing"))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("not found");
        assertThatThrownBy(() -> InertiaPage.fromJson(BARE)
            .withExecutor((url, component, version, only, except) -> InertiaPage.fromJson(BARE))
            .loadDeferredProps())
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("No deferred props");
    }

    @Test
    void accessorsExposePageMetadataAndFlags() {
        var page = page();
        assertThat(page.toPageObject().component()).isEqualTo("Persons/Index");
        assertThat(page.flash()).containsEntry("success", "ok");
        assertThat(page.flash("success")).isEqualTo("ok");
        assertThat(page.encryptHistory()).isTrue();
        assertThat(page.clearHistory()).isTrue();
        assertThat(page.preserveFragment()).isTrue();
        assertThat(page.assertEncryptHistory(true)).isSameAs(page);
        assertThat(page.assertClearHistory(true)).isSameAs(page);
        assertThat(page.assertPreserveFragment(true)).isSameAs(page);
        assertThat(page.assertFlash("success", "ok")).isSameAs(page);

        var bare = InertiaPage.fromJson(BARE);
        assertThat(bare.flash()).isEmpty();
        assertThat(bare.flash("missing")).isNull();
        assertThat(bare.encryptHistory()).isNull();
        assertThat(bare.clearHistory()).isNull();
        assertThat(bare.preserveFragment()).isNull();
    }

    @Test
    void assertionFailuresExposeEveryGuard() {
        var page = page();

        assertThatThrownBy(() -> page.assertHasProps("missing"))
            .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> page.assertHasProps(Map.of("missing", 1)))
            .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> page.assertHasProps(Map.of("total", 99)))
            .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> page.assertPropExists("missing"))
            .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> page.assertPropCount("missing", 1))
            .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> page.assertPropCount("total", 1))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("Collection, Map or Array");
        assertThatThrownBy(() -> page.assertPropMap("total", map -> { }))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("to be a Map");

        assertThat(page.assertPropCount("settings", 1)).isSameAs(page);
        assertThat(page.assertPropCount("array", 3)).isSameAs(page);
        assertThat(page.assertPropCount("persons", 1)).isSameAs(page);

        assertThatThrownBy(() -> InertiaPage.fromJson(BARE).assertDeferredProps())
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("there were none");
        assertThatThrownBy(() -> page.assertDeferredPropsInGroup("missing"))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("Expected deferred group");
        assertThatThrownBy(() -> InertiaPage.fromJson(BARE).assertOnceProps())
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("there were none");
        assertThatThrownBy(() -> InertiaPage.fromJson(BARE).assertScrollProps())
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("there were none");
        assertThatThrownBy(() -> page.assertScrollProps("missing"))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("Expected scroll prop");
        assertThatThrownBy(() -> page.assertMeta("missing", 1))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("to be present");
        assertThatThrownBy(() -> InertiaPage.fromJson(BARE).assertRescuedProps())
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("there were none");
        assertThatThrownBy(() -> page.assertRescuedProps("missing"))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("Expected rescued prop");

        assertThatThrownBy(() -> page.assertEncryptHistory(false))
            .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> page.assertClearHistory(false))
            .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> page.assertPreserveFragment(false))
            .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> page.assertFlash("missing", 1))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("to be present");
        assertThatThrownBy(() -> page.assertFlash("success", "other"))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("to equal");
    }

    @Test
    void dumpsPrintThePageAndOneProp() {
        var original = System.out;
        var buffer = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(buffer));
            page().dump().dump("total");
        } finally {
            System.setOut(original);
        }
        assertThat(buffer.toString()).contains("InertiaPage Dump")
            .contains("Component: Persons/Index")
            .contains("InertiaPage Dump Prop: total");
    }
}
