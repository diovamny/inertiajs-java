# Testing utilities parity — Spring vs Quarkus (0.0.8)

This is the API reference for the A04 testing utilities. Both adapters expose
the same operations with the naming conventions of their own modules; every
signature below was checked against the 0.0.8 source in this repository.

## `InertiaPage` — factories and getters

| Operation | Spring (`io.github.diovamny.spring.inertia.testing.InertiaPage`) | Quarkus (`io.github.diovamny.quarkus.inertia.testing.InertiaPage`) |
|---|---|---|
| Parse JSON | `static InertiaPage fromJson(String json)`, `fromJson(String, tools.jackson.databind.ObjectMapper)` | `static InertiaPage fromJson(String json)`, `fromJson(String, com.fasterxml.jackson.databind.ObjectMapper)` |
| Parse initial HTML (A04.2) | `static InertiaPage fromHtml(String html)`, `fromHtml(String, ObjectMapper)` | `static InertiaPage fromHtml(String html)`, `fromHtml(String, ObjectMapper)` |
| Wrap a response/page | `static InertiaPage from(MvcResult)`, `from(MockMvc, MvcResult)`, `from(MockMvc, String url)` | `static InertiaPage from(PageObject page)` — **no `from(Response)`**; use `fromJson(response.asString())` |
| Getters | `component()`, `props()`, `url()`, `version()`, `flash()`, `prop(key)`, `hasProp(key)` | `component()`, `props()`, `url()`, `version()`, `flash()`, `prop(key)`, `hasProp(key)`, `toPageObject()` |

There are no `getComponent()` / `getProps()` methods, and no `assertPropAbsent`
method; use `component()` / `props()` / `assertNoProp(key)` (alias:
`assertMissing(key)`).

## `InertiaPage` — A04 assertions

Both adapters provide exactly:

```java
InertiaPage assertPropIsNull(String key);                 // present and explicitly null
InertiaPage assertBigIntProp(String key, String digits);  // {"$bigint":"<digits>"}
InertiaPage assertBigIntProp(String key, Number expected);
```

They leave absent keys to `assertNoProp(key)` / `missing(path)`, so all three
states — absent, `null`, unsafe integer — are distinguishable (A04.3).

## `withSharedData` — seeding shared props (A04)

Both adapters provide a dedicated helper class in their `testing` package and
an identical convenience delegate on `InertiaPage`:

```java
// spring-inertia: io.github.diovamny.spring.inertia.testing.InertiaTestData
// quarkus-inertia: io.github.diovamny.quarkus.inertia.testing.InertiaTestData
public static SharedDataRegistry withSharedData(SharedDataRegistry registry, String key, Object value);
public static SharedDataRegistry withSharedData(SharedDataRegistry registry, Map<String, Object> values);
```

```java
// also available on both InertiaPage classes
InertiaPage.withSharedData(registry, key, value);
InertiaPage.withSharedData(registry, map);
```

The helper returns the same registry so calls can be chained. It writes through
the module's own registry API, seeding **shared** (not page-local) props:

| Adapter | Single key | Map | Read back |
|---|---|---|---|
| Spring | `SharedDataRegistry.setSharedProp(key, value)` | `setSharedProps(map)` | `sharedProp(key)` / `sharedProps()` |
| Quarkus | `SharedDataRegistry.set(key, value)` | `setAll(map)` | `getShared()` / `get(key)` / `isShared(key)` |

A `null` value seeds a present-but-null key; a `null` values map is a no-op.
`registry` and `key` are required (null throws `NullPointerException`).

## `initialDeferredProps` — server metadata vs client snapshot (A04)

`PageObject` keeps `initialDeferredProps` (server metadata, `group -> [paths]`)
separate from `deferredProps` (the client-preserved snapshot). Only the server
field is set by the adapters; it is `null` on ordinary responses and omitted
from the wire by `@JsonInclude(NON_NULL)`, so no emission is forced on every
response.

`CamelizeProps.apply(PageObject)` transforms both fields' **paths** with the
prop path mapping (group keys stay intact) and is idempotent: applying it a
second time produces an equal page object, so there is no double
transformation. The core regression test is `CamelizePropsTest.
initialDeferredProps_areTransformedOnTheServerWithoutForcedEmissionOrDoubleTransform`.

## `forgetFlashed` (already delivered)

`Inertia.forgetFlashed(String... keys)` in both adapters removes only the
named flash keys and leaves the other flash values and validation errors
untouched.
