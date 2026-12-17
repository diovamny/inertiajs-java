package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.model.InertiaConfigurationException;
import io.github.diovamny.inertia.core.model.LivePropMetadata;
import io.github.diovamny.inertia.core.model.OnceProp;
import io.github.diovamny.inertia.core.model.PageObject;

/** P1-5 unified `camelizeProps`. */
class CamelizePropsTest {

    private static PageObject page(Map<String, Object> props, Map<String, Object> flash,
            Map<String, List<String>> deferred, List<String> merge, List<String> prepend,
            List<String> deep, List<String> matchOn, Map<String, OnceProp> once,
            Map<String, Map<String, Object>> scroll, List<String> shared, List<String> rescued,
            Map<String, LivePropMetadata> live) {
        return new PageObject("Users/Index", props, "/users", "v1",
            flash, deferred, merge, prepend, deep, matchOn, once, scroll, shared, rescued,
            Map.of(), null, null, null, null, live);
    }

    @Test
    void camelizesRecursively_props_flash_errors() {
        var props = new LinkedHashMap<String, Object>();
        props.put("user_id", 1);
        var address = new LinkedHashMap<String, Object>();
        address.put("city_name", "Madrid");
        address.put("postal_code", 28001);
        props.put("address", address);
        var items = new java.util.ArrayList<Object>();
        items.add(Map.of("item_name", "a", "item_id", 1));
        props.put("items", items);
        props.put("errors", Map.of("address_city", List.of("required"), "user_name", List.of("x")));
        // `errors` key inside props

        var flashIn = new LinkedHashMap<String, Object>();
        flashIn.put("success_msg", "ok");
        flashIn.put("errors", Map.of("user_name", List.of("x"), "address_city", List.of("y")));

        var out = CamelizeProps.apply(page(props, flashIn, null, null, null, null, null, null, null, null, null, null));

        var outProps = out.props();
        assertThat(outProps).containsKey("userId").doesNotContainKey("user_id");
        @SuppressWarnings("unchecked")
        var addr = (Map<String, Object>) outProps.get("address");
        assertThat(addr).containsKey("cityName").containsKey("postalCode").doesNotContainKeys("city_name", "postal_code");
        @SuppressWarnings("unchecked")
        var list = (List<Map<String, Object>>) outProps.get("items");
        assertThat(list.get(0)).containsKey("itemName").containsKey("itemId").doesNotContainKeys("item_name", "item_id");
        @SuppressWarnings("unchecked")
        var errors = (Map<String, Object>) outProps.get("errors");
        assertThat(errors).containsKey("addressCity").containsKey("userName").doesNotContainKeys("address_city", "user_name");

        var flash = out.flash();
        assertThat(flash).containsKey("successMsg").doesNotContainKey("success_msg");
        @SuppressWarnings("unchecked")
        var flashErrors = (Map<String, Object>) flash.get("errors");
        assertThat(flashErrors).containsKey("userName").containsKey("addressCity").doesNotContainKeys("user_name", "address_city");

        assertThat(out.component()).isEqualTo("Users/Index");   // untouched
        assertThat(out.url()).isEqualTo("/users");
    }

    @Test
    void scalarValuesUntouched() {
        var props = Map.<String, Object>of("user_name", "snake_case_value", "nested", Map.of("some_key", "some_value"));
        var out = CamelizeProps.apply(page(props, null, null, null, null, null, null, null, null, null, null, null));
        assertThat(out.props()).containsEntry("userName", "snake_case_value");   // values not transformed
        @SuppressWarnings("unchecked")
        var nested = (Map<String, Object>) out.props().get("nested");
        assertThat(nested).containsEntry("someKey", "some_value");
    }

    @Test
    void metadataPropPathsRemapped_keysAndNamesUnaffected() {
        var props = Map.<String, Object>of(
            "user_id", 1,
            "address", Map.of("city_name", "x"),
            "items", List.of(Map.of("item_id", 1, "item_name", "a")),
            "group_thing", 1);
        var deferred = Map.of(
            "default_group", List.of("user_id", "address.city_name", "items.0.item_name"),
            "sidebar_key", List.of("group_thing"));
        var merge = List.of("items", "address.city_name", "items.0.item_name", "user_id");
        var prepend = List.of("items.0.item_name");
        var deep = List.of("address.city_name");
        var matchOn = List.of("items.item_id", "items.0.item_id");
        var once = Map.of(
            "custom_once_key", new OnceProp("user_id", null),
            "address_once", new OnceProp("address.city_name", 123L));   // custom onceKey intact
        var scroll = Map.of("items", Map.of("match_on", 1));   // scroll key remap; inner scroll metadata untouched
        var scrollProps = Map.<String, Map<String, Object>>of("user_id", Map.of("matchOn", List.of("user_id")));   // prop key remap; inner matchOn VALUE not metadata path remap per req
        var shared = List.of("user_id", "address.city_name");
        var rescued = List.of("user_id", "address.city_name", "items.0.item_name");
        var live = Map.of("user_id", new LivePropMetadata(List.of(), null));
        var liveMap = Map.<String, LivePropMetadata>of();   // separate to avoid inference issues

        var out = CamelizeProps.apply(page(props, null, deferred, merge, prepend, deep, matchOn,
            once, scrollProps, shared, rescued, Map.of("user_id", new LivePropMetadata(List.of(), null))));

        // deferred groups intact; inner paths transformed
        assertThat(out.deferredProps()).containsKey("default_group").containsKey("sidebar_key");
        assertThat(out.deferredProps().get("default_group"))
            .contains("userId", "address.cityName", "items.0.itemName");
        assertThat(out.deferredProps().get("sidebar_key")).contains("groupThing");

        assertThat(out.mergeProps()).contains("items", "address.cityName", "items.0.itemName", "userId");
        assertThat(out.prependProps()).contains("items.0.itemName");
        assertThat(out.deepMergeProps()).contains("address.cityName");
        assertThat(out.matchPropsOn()).contains("items.itemId", "items.0.itemId");   // both transformed (not just `.id`)
        assertThat(out.onceProps()).containsKeys("custom_once_key", "address_once");   // onceKey intact
        assertThat(out.onceProps().get("custom_once_key").prop()).isEqualTo("userId");
        assertThat(out.onceProps().get("address_once").prop()).isEqualTo("address.cityName");
        assertThat(out.onceProps().get("custom_once_key").expiresAt()).isNull();
        assertThat(out.onceProps().get("address_once").expiresAt()).isEqualTo(123L);

        assertThat(out.scrollProps()).containsKey("userId").doesNotContainKey("user_id");   // prop key remap
        assertThat(out.sharedProps()).contains("userId", "address.cityName");
        assertThat(out.rescuedProps()).contains("userId", "address.cityName", "items.0.itemName");
        assertThat(out.liveProps()).containsKey("userId").doesNotContainKey("user_id");
    }

    @Test
    void livePropsKeysRemapped_channelAndParamsUntouched() {
        // Construct live metadata with channel name + params; verify channel
        // name + event names + params keys aren't transformed.
        var channel = new io.github.diovamny.inertia.core.model.LiveChannel(
            "orders.1", "private", Map.of("user_id", 1, "account_name", "x"));
        var listener = new io.github.diovamny.inertia.core.model.LivePropListener(channel, "OrderUpdated", "user_created");
        var metadata = new LivePropMetadata(List.of(listener), 100);
        var out = CamelizeProps.apply(page(Map.of("user_id", 1), null, null, null, null, null, null, null, null, null, null,
            Map.of("user_id", metadata)));

        var transformed = out.liveProps().get("userId");
        var listenerOut = transformed.listeners().get(0);
        assertThat(listenerOut.channel().name()).isEqualTo("orders.1");   // channel name intact
        assertThat(listenerOut.channel().params()).containsKeys("user_id", "account_name");   // LiveChannel.params intact
        assertThat(listenerOut.events()).contains("OrderUpdated", "user_created");   // event names intact
    }

    @Test
    void transformDeferredProps_preservesGroups_transformsPaths() {
        var in = Map.of(
            "default", List.of("user_id", "address.city_name", "items.0.item_name"),
            "sidebar", List.of("group_thing"));
        var out = CamelizeProps.transformDeferredProps(in, Map.of());
        assertThat(out).containsOnlyKeys("default", "sidebar");
        assertThat(out.get("default")).contains("userId", "address.cityName", "items.0.itemName");
        assertThat(out.get("sidebar")).contains("groupThing");
    }

    @Test
    void transformInitialDeferredProps_shape() {
        // `initialDeferredProps` uses `group -> [paths]`, same transformer.
        var in = Map.of("initial_group", List.of("user_id", "items.0.item_name"));
        var out = CamelizeProps.transformDeferredProps(in, Map.of());
        assertThat(out).containsKey("initial_group");   // group key intact
        assertThat(out.get("initial_group")).contains("userId", "items.0.itemName");
    }

    @Test
    void keyCollisionFailsNeverSilentlyOverwrites() {
        var props = new LinkedHashMap<String, Object>();
        props.put("user_id", 1);
        props.put("userId", 2);
        assertThatThrownBy(() -> CamelizeProps.apply(page(props, null, null, null, null, null, null, null, null, null, null, null)))
            .isInstanceOf(InertiaConfigurationException.class);

        // nested collision
        var nested = new LinkedHashMap<String, Object>();
        nested.put("user_id", 1);
        nested.put("userId", 2);
        var outer = Map.<String, Object>of("address", nested);
        assertThatThrownBy(() -> CamelizeProps.apply(page(outer, null, null, null, null, null, null, null, null, null, null, null)))
            .isInstanceOf(InertiaConfigurationException.class);
    }

    @Test
    void pathsStillPointToSameProp_dottedAndIndices() {
        var props = Map.<String, Object>of(
            "user_id", 1,
            "address", Map.of("city_name", "x"),
            "items", List.of(Map.of("item_name", "a")));
        var merge = List.of("user_id", "address.city_name", "items.0.item_name");
        var out = CamelizeProps.apply(page(props, null, null, merge, null, null, null, null, null, null, null, null));
        // original->final: `address.city_name`->`address.cityName`, `items.0.item_name`->`items.0.itemName`
        assertThat(out.mergeProps()).contains("userId", "address.cityName", "items.0.itemName");
    }

    @Test
    void notAppliedTwice() {
        var props = Map.<String, Object>of("user_id", 1, "address", Map.of("city_name", "x"));
        var merge = List.of("user_id", "address.city_name");
        var once = CamelizeProps.apply(page(props, null, null, merge, null, null, null, null, null, null, null, null));
        var twice = CamelizeProps.apply(once);
        assertThat(twice).isEqualTo(once);   // no double transformation
    }

    @Test
    void transformPath_segments() {
        assertThat(CamelizeProps.transformPath("address.city_name")).isEqualTo("address.cityName");
        assertThat(CamelizeProps.transformPath("items.0.item_name")).isEqualTo("items.0.itemName");
        assertThat(CamelizeProps.transformPath("items[0].item_name")).isEqualTo("items[0].itemName");
        assertThat(CamelizeProps.transformPath("user_id")).isEqualTo("userId");
    }

    @Test
    void initialDeferredProps_areTransformedOnTheServerWithoutForcedEmissionOrDoubleTransform() throws Exception {
        // The server metadata field is distinct from the client-preserved
        // deferredProps snapshot: both are `group -> [paths]`, only the server
        // field is set here (A04 initialDeferredProps separation).
        var props = Map.<String, Object>of("user_id", 1, "address", Map.of("city_name", "x"));
        var initial = Map.of("initial_group", List.of("user_id", "address.city_name"));
        var input = new PageObject("Users/Index", props, "/users", "v1",
            null, null, null, null, null, null, null, null, null, null,
            Map.of(), null, null, null, null, Map.of(), initial);

        var out = CamelizeProps.apply(input);

        assertThat(out.initialDeferredProps()).containsOnlyKeys("initial_group");
        assertThat(out.initialDeferredProps().get("initial_group"))
            .containsExactly("userId", "address.cityName");
        assertThat(out.deferredProps()).isNull();   // not the client-preserved snapshot
        assertThat(out.props()).containsKeys("userId", "address").doesNotContainKey("user_id");

        // No emission forced on every response: a page without the snapshot
        // keeps it null, and @JsonInclude(NON_NULL) omits the key from the wire.
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var bare = CamelizeProps.apply(new PageObject("Bare", Map.of(), "/bare", "v1"));
        assertThat(bare.initialDeferredProps()).isNull();
        assertThat(mapper.writeValueAsString(bare)).doesNotContain("initialDeferredProps");

        var json = mapper.writeValueAsString(out);
        assertThat(json).contains("initialDeferredProps").contains("address.cityName");

        // Applying the transformation twice must be a no-op (no double transform).
        assertThat(CamelizeProps.apply(out)).isEqualTo(out);
    }
}
