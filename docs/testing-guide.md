# Testing Guide — Inertia.js Java Adapters

This guide explains how to write tests for Inertia.js responses in both the **Spring Boot** and **Quarkus** adapters.

---

## Table of Contents

1. [Spring Boot — MockMvc](#spring-boot--mockmvc)
2. [Quarkus — REST-assured + InertiaPage](#quarkus--rest-assured--inertiapage)
3. [Common Patterns](#common-patterns)
4. [End-to-End — Playwright](#end-to-end--playwright)

---

## Spring Boot — MockMvc

### Setup

```xml
<dependency>
    <groupId>io.github.diovamny</groupId>
    <artifactId>spring-inertia</artifactId>
</dependency>
```

```java
@SpringBootTest
@AutoConfigureMockMvc
class MyInertiaTest {
    @Autowired MockMvc mvc;
}
```

### InertiaResultMatchers

`InertiaResultMatchers` provides a fluent DSL for asserting Inertia responses on `MockMvc` `ResultActions`.

```java
import io.github.diovamny.spring.inertia.testing.InertiaResultMatchers;

result.andExpect(InertiaResultMatchers.inertia().component("Dashboard"))
      .andExpect(InertiaResultMatchers.inertia().prop("user.name", "Alice"))
      .andExpect(InertiaResultMatchers.inertia().prop("count", 42))
      .andExpect(InertiaResultMatchers.inertia().url("/dashboard"))
      .andExpect(InertiaResultMatchers.inertia().encryptHistory(true))
      .andExpect(InertiaResultMatchers.inertia().clearHistory(false))
      .andExpect(InertiaResultMatchers.inertia().preserveFragment(true))
      .andExpect(InertiaResultMatchers.inertia().hasDeferredProps("heavyData"))
      .andExpect(InertiaResultMatchers.inertia().hasRescuedProps("user"));
```

| Matcher | Description |
|---------|-------------|
| `component(name)` | Asserts the rendered component name |
| `url(path)` | Asserts the canonical URL |
| `version(v)` | Asserts the asset version string |
| `hasProp(key)` | Asserts a prop key exists (also supports dot notation) |
| `prop(key, value)` / `prop(dotPath, value)` | Asserts a prop value; overloads accept a Hamcrest `Matcher<?>` too |
| `hasProps(keys...)` / `hasProps(map)` | Asserts multiple prop keys exist / values match |
| `exactProps(map)` | Asserts the full props map |
| `noProp(key)` / `missing(key)` | Asserts a prop key is absent |
| `propCount(key, count)` | Asserts element count of a Collection, Map or Array prop |
| `flash(key, value)` | Asserts a flash entry (also accepts a `Matcher<?>`) |
| `hasDeferredProps(keys...)` / `hasDeferredGroup(group, keys...)` / `hasNoDeferredProps()` | Asserts deferred props / a specific group / none |
| `hasMergeProps(keys...)` / `hasPrependProps(keys...)` / `hasDeepMergeProps(keys...)` / `hasMatchPropsOn(fields...)` | Asserts merge metadata |
| `hasOnceProps(keys...)` / `hasNoOnceProps()` / `hasScrollProps(keys...)` / `hasRescuedProps(keys...)` | Asserts the remaining metadata sections |
| `encryptHistory(bool)` / `clearHistory(bool)` / `preserveFragment(bool)` | Asserts the history flags (the boolean argument is required) |
| `meta(key, value)` | Asserts a metadata entry |
| `dump()` / `dump(key)` | Prints the payload (or one prop) for debugging |

### InertiaPage (Spring)

For richer assertions, parse the response into an `InertiaPage`:

```java
import io.github.diovamny.spring.inertia.testing.InertiaPage;

InertiaPage page = InertiaPage.from(mvcResult);

page.assertComponent("Home")
    .assertProp("title", "Welcome")
    .assertPropExists("user")
    .assertNoProp("secret")
    .assertPropIsNull("deletedAt")
    .assertBigIntProp("big", "9007199254740993")
    .assertUrl("/home")
    .assertEncryptHistory(false)
    .assertClearHistory(false)
    .assertPreserveFragment(false)
    .dump();
```

| Method | Description |
|--------|-------------|
| `fromJson(json)` / `fromJson(json, mapper)` | Parses a JSON page payload |
| `fromHtml(html)` / `fromHtml(html, mapper)` | Parses the v3 bootstrap script of an initial HTML document (A04.2) |
| `from(result)` | Wraps a MockMvc `MvcResult` |
| `from(mockMvc, result)` / `from(mockMvc, url)` | Wraps a result / performs an initial `X-Inertia` GET, with reload support |
| `withClient(mockMvc)` / `withExecutor(executor)` | Attaches the client used by active reloads |
| `reloadOnly(props...)` / `reloadExcept(props...)` | Actively reloads requesting / excluding the given props |
| `loadDeferredProps(group?, callback?)` | Actively reloads deferred props (all groups or one group) |
| `component()` / `props()` / `url()` / `version()` | Getters (not `getComponent()` / `getProps()`) |
| `prop(key)` / `hasProp(key)` / `flash(key)` | Reads one prop / checks presence / reads one flash value |
| `assertComponent(name)` / `assertUrl(url)` / `assertVersion(v)` | Asserts the top-level fields (returns `this`) |
| `assertProp(key, value)` / `where(path, value)` / `has(path, count)` / `missing(path)` | Asserts values and deep dot/index paths (Laravel `where`/`count`/`missing` parity) |
| `assertPropExists(key)` / `assertNoProp(key)` / `assertMissing(key)` | Asserts presence / absence; `assertMissing` is an alias of `assertNoProp` (there is no `assertPropAbsent`) |
| `assertPropIsNull(key)` / `assertBigIntProp(key, digitsOrNumber)` | Distinguishes an explicit `null` from an absent key and checks a `$bigint` marker without rounding (A04.3) |
| `assertPropCount(key, count)` / `assertPropMap(key, callback)` / `assertHasProps(keys...)` / `assertHasProps(map)` / `assertHasExactProps(map)` / `dumpDiff(page)` | Collection/Map/Array counts, nested map assertions and diffs |
| `assertDeferredProps(keys...)` / `assertDeferredPropsInGroup(group, keys...)` / `assertNoDeferredProps()` | Deferred metadata assertions |
| `assertMergeProps` / `assertPrependProps` / `assertDeepMergeProps` / `assertMatchPropsOn` / `assertOnceProps` / `assertNoOnceProps` / `assertScrollProps` / `assertSharedProps` / `assertRescuedProps` / `assertMeta(key, value)` | The remaining metadata assertions |
| `assertFlash(key, value)` / `assertEncryptHistory(bool)` / `assertClearHistory(bool)` / `assertPreserveFragment(bool)` | Flash and history assertions |
| `withSharedData(registry, key, value)` / `withSharedData(registry, map)` | Seeds shared props into the request's `SharedDataRegistry` (A04) |
| `dump()` / `dump(key)` | Prints the page (or one prop) to stdout |

### Spring Example Tests

```java
@Test
void dashboardRendersUserProps() throws Exception {
    mvc.perform(get("/dashboard").header("X-Inertia", "true"))
        .andExpect(status().isOk())
        .andExpect(header().string("X-Inertia", "true"))
        .andExpect(InertiaResultMatchers.inertia().component("Dashboard"))
        .andExpect(InertiaResultMatchers.inertia().hasProp("user.name", "Alice"));
}

@Test
void partialReloadOnlyFetchesRequestedProps() throws Exception {
    mvc.perform(get("/dashboard")
            .header("X-Inertia", "true")
            .header("X-Inertia-Partial-Component", "Dashboard")
            .header("X-Inertia-Partial-Data", "user"))
        .andExpect(status().isOk())
        .andExpect(InertiaResultMatchers.inertia().hasProp("user"))
        .andExpect(InertiaResultMatchers.inertia().component("Dashboard"));
}

@Test
void versionMismatchReturns409() throws Exception {
    mvc.perform(get("/page")
            .header("X-Inertia", "true")
            .header("X-Inertia-Version", "old-version"))
        .andExpect(status().isConflict())
        .andExpect(header().exists("X-Inertia-Location"));
}
```

---

## Quarkus — REST-assured + InertiaPage

### Setup

```java
@QuarkusTest
class MyInertiaTest { }
```

### InertiaPage (Quarkus)

```java
import io.github.diovamny.quarkus.inertia.testing.InertiaPage;

String json = given()
    .header("X-Inertia", "true")
    .when().get("/dashboard")
    .then().statusCode(200)
    .extract().asString();

InertiaPage page = InertiaPage.fromJson(json);

page.assertComponent("Dashboard")
    .assertProp("user.name", "Alice")
    .assertPropExists("notifications")
    .assertNoProp("secret")
    .assertPropIsNull("deletedAt")
    .assertBigIntProp("big", 9007199254740993L)
    .assertUrl("/dashboard")
    .assertEncryptHistory(false)
    .dump();
```

There is no `from(Response)` overload: extract the body with `asString()` and
parse it with `fromJson(...)` (or use `fromHtml(...)` for an initial HTML
visit).

| Method | Description |
|--------|-------------|
| `fromJson(json)` / `fromJson(json, mapper)` | Parses a JSON page payload (uses Jackson `ObjectMapper`) |
| `fromHtml(html)` / `fromHtml(html, mapper)` | Parses the v3 bootstrap script of an initial HTML document (A04.2) |
| `from(pageObject)` | Wraps an existing `PageObject` |
| `toPageObject()` | Returns the wrapped `PageObject` |
| `withExecutor(executor)` | Attaches an `InertiaReloadExecutor` for active reloads |
| `reloadOnly(props...)` / `reloadExcept(props...)` | Actively reloads requesting / excluding the given props |
| `loadDeferredProps(group?, callback?)` | Actively reloads deferred props (all or by group) |
| `component()` / `props()` / `url()` / `version()` | Getters (not `getComponent()` / `getProps()`) |
| `prop(key)` / `hasProp(key)` / `flash(key)` | Reads one prop / checks presence / reads one flash value |
| `assertComponent(name)` / `assertUrl(url)` / `assertVersion(v)` | Asserts the top-level fields (fluent) |
| `assertProp(dotPath, value)` / `where(path, value)` / `has(path, count)` / `missing(path)` | Asserts values and deep dot/index paths |
| `assertPropExists(key)` / `assertNoProp(key)` / `assertMissing(key)` | Asserts presence / absence (`assertMissing` is an alias) |
| `assertPropIsNull(key)` / `assertBigIntProp(key, digitsOrNumber)` | Distinguishes an explicit `null` from an absent key and checks a `$bigint` marker without rounding (A04.3) |
| `assertPropCount(key, count)` / `assertPropMap(key, callback)` / `assertHasProps(keys...)` / `assertHasProps(map)` / `assertHasExactProps(map)` / `dumpDiff(page)` | Collection/Map/Array counts, nested map assertions and diffs |
| `assertDeferredProps(props...)` / `assertDeferredPropsInGroup(group, props...)` / `assertNoDeferredProps()` | Deferred metadata assertions |
| `assertMergeProps` / `assertPrependProps` / `assertDeepMergeProps` / `assertMatchPropsOn` / `assertOnceProps` / `assertNoOnceProps` / `assertScrollProps` / `assertRescuedProps` / `assertMeta(key, value)` | The remaining metadata assertions |
| `assertFlash(key, value)` / `assertEncryptHistory(bool)` / `assertClearHistory(bool)` / `assertPreserveFragment(bool)` | Flash and history assertions |
| `withSharedData(registry, key, value)` / `withSharedData(registry, map)` | Seeds shared props into the current request's `SharedDataRegistry` (A04) |
| `dump()` / `dump(key)` | Prints the page (or one prop) to stdout |

### Quarkus Example Tests

```java
@Test
void dashboardRendersProps() {
    String json = given()
        .header("X-Inertia", "true")
        .when().get("/dashboard")
        .then().statusCode(200)
        .extract().asString();
    InertiaPage page = InertiaPage.fromJson(json);
    page.assertComponent("Dashboard")
        .assertProp("user.name", "Alice");
}

@Test
void versionMismatchReturns409() {
    given()
        .header("X-Inertia", "true")
        .header("X-Inertia-Version", "stale")
        .when().get("/page")
        .then()
        .statusCode(409)
        .header("X-Inertia-Location", notNullValue());
}
```

---

## Common Patterns

### Testing Shared Data

Shared props can be seeded into the real registry before the visit with the
`withSharedData` testing helper (A04, Laravel parity). Exact signatures in
**both** adapters — `io.github.diovamny.spring.inertia.testing.InertiaTestData`
and `io.github.diovamny.quarkus.inertia.testing.InertiaTestData`:

```java
public static SharedDataRegistry withSharedData(SharedDataRegistry registry, String key, Object value);
public static SharedDataRegistry withSharedData(SharedDataRegistry registry, Map<String, Object> values);
```

Each adapter's `InertiaPage` also exposes the same two static convenience
delegates (`InertiaPage.withSharedData(registry, ...)`). The helper returns
the same registry for chaining, uses the module's own shared-prop API
(Spring: `setSharedProp` / `setSharedProps`; Quarkus: `set` / `setAll`), and a
`null` value map is a no-op.

```java
// Spring — request-scoped registry
@Autowired SharedDataRegistry sharedData;
InertiaTestData.withSharedData(sharedData, Map.of("auth", Map.of("name", "Alice")));
// or: InertiaTestData.withSharedData(sharedData, "appName", "Inertia");

result.andExpect(InertiaResultMatchers.inertia().hasProp("auth.user"));

// Quarkus — registry for the current request
@Inject SharedDataRegistry sharedData;
InertiaTestData.withSharedData(sharedData, "auth", Map.of("name", "Alice"));

page.assertPropExists("auth")
    .assertProp("auth.user.email", "alice@example.com");
```

### Testing HTML visits, nulls and big integers (A04)

`fromHtml` parses the v3 bootstrap of an initial HTML document into the same
page model as `fromJson`, so an HTML visit can be compared with its JSON twin.
The assertion utilities keep absent keys, explicit `null` values and unsafe
integers distinct:

```java
// Spring and Quarkus (same method names on both InertiaPage classes)
InertiaPage fromHtml = InertiaPage.fromHtml(html);
InertiaPage fromJson = InertiaPage.fromJson(json);
fromHtml.dumpDiff(fromJson);                 // component(), props(), ... must match

fromHtml.assertPropIsNull("deletedAt")       // key present, value null
        .assertNoProp("secret")              // key absent (alias: assertMissing)
        .assertBigIntProp("big", "9007199254740993");  // {"$bigint":"..."}, no rounding
```

### Testing viewData (HTML only)

```java
// Spring — no X-Inertia header, returns full HTML
mvc.perform(get("/home"))
    .andExpect(content().string(containsString("My App Title")));

// Quarkus
given().when().get("/home")
    .then().body(containsString("My App Title"));
```

### Testing First Visit (Full HTML)

```java
// Spring
mvc.perform(get("/"))
    .andExpect(content().string(containsString("id=\"app\"")));

// Quarkus
given().when().get("/")
    .then().body(containsString("data-page="));
```

### Debugging with dump()

```java
page.assertComponent("Dashboard")
    .dump()    // prints JSON here for debugging
    .assertProp("user.name", "Alice");
```

---

## End-to-End — Playwright

Browser contracts against the real demos with the official `@inertiajs/*`
clients (pinned `3.11.0`). Specs live in `e2e/` (`inertia-contracts`,
`live-props-contracts`, `pingcrm-contracts`, `feature-matrix`,
`ssr-contracts`, `ssr-hydration`); each run targets
**one booted demo** selected with `E2E_BASE_URL`. This is the procedure the
`e2e` CI job follows, verified end-to-end on 2026-09-24 (118/118 green).

`e2e/ssr-hydration.spec.ts` (A03) is not part of the generic matrix: it needs
a booted demo **plus** the SSR sidecar, so it runs in the `ssr-e2e` CI job next
to `ssr-contracts.spec.ts`, once per framework (`E2E_SSR_FRAMEWORK`, from the
matrix) and once more on the reactive `/ssr-rx` route. From a local shell it is
run explicitly:

```bash
cd e2e
E2E_SSR_FRAMEWORK=vue E2E_BASE_URL=http://localhost:8080 \
  npx playwright test --config playwright.config.ts ssr-hydration.spec.ts
```

### 1. Package the demos (once)

```bash
./mvnw -B -DskipTests install -P archetypes   # adapters + archetypes to ~/.m2
./mvnw -B -DskipTests package -Pexamples \
  -pl examples/spring/spring-kitchen-sink,examples/spring/spring-pingcrm,\
examples/spring/spring-pingcrm-react,examples/spring/spring-pingcrm-svelte,\
examples/quarkus/kitchen-sink,examples/quarkus/pingcrm,\
examples/quarkus/pingcrm-react,examples/quarkus/quarkus-pingcrm-svelte
```

### 2. Boot one demo (CWD = module dir, H2 files resolve relative)

| Demo | Port | Health | Spec(s) |
|---|---|---|---|
| `examples/spring/spring-kitchen-sink` | 8080 | `/actuator/health` | `inertia-contracts` + `live-props-contracts` |
| `examples/quarkus/kitchen-sink` | 8081 | `/q/health` | `inertia-contracts` + `live-props-contracts` |
| `examples/spring/spring-pingcrm` | 8080 | `/actuator/health` | `pingcrm-contracts.spec.ts` |
| `examples/spring/spring-pingcrm-react` | 8080 | `/actuator/health` | `pingcrm-contracts` + `feature-matrix` |
| `examples/spring/spring-pingcrm-svelte` | 8181 | `/actuator/health` | `pingcrm-contracts` + `feature-matrix` |
| `examples/quarkus/pingcrm` | 8081 | `/q/health` | `pingcrm-contracts.spec.ts` |
| `examples/quarkus/pingcrm-react` | 8080 | `/q/health` | `pingcrm-contracts` + `feature-matrix` |
| `examples/quarkus/quarkus-pingcrm-svelte` | 8082 | `/q/health` | `pingcrm-contracts` + `feature-matrix` |

```bash
cd examples/spring/spring-pingcrm-react
java -jar target/spring-pingcrm-react-0.0.8.jar
# Quarkus over plain http needs:
#   QUARKUS_REST_CSRF_COOKIE_FORCE_SECURE=false java -jar target/quarkus-app/quarkus-run.jar
```

### 3. Run the specs (serial, warmed up)

```bash
cd e2e
E2E_BASE_URL=http://localhost:8080 npx playwright test --config playwright.config.ts \
  --reporter=line --workers=1 pingcrm-contracts.spec.ts feature-matrix.spec.ts
```

Run **serially (`--workers=1`) after a warm-up request** (one `GET /login`
+ one `GET /e2e-probe`): on cold/slow machines, parallel workers against a
freshly booted demo produce flakes (observed 2026-09-24: 7/11 cold-parallel
vs 11/11 warm-serial on the same demo, root cause confirmed as cold-start
contention, not product behavior). CI sets `workers: 1` via `$CI`.

### 4. SSR (E2E-09): generated starter + sidecar

```bash
# generate (archetype default appName is already "Hello Inertia")
./mvnw -B archetype:generate -DarchetypeCatalog=local \
  -DarchetypeGroupId=io.github.diovamny \
  -DarchetypeArtifactId=inertia-spring-vue-archetype -DarchetypeVersion=0.0.8 \
  -DgroupId=com.acme -DartifactId=hello-inertia -Dpackage=com.acme.hello \
  -DinertiaAdapterVersion=0.0.8 -DjavaVersion=21 -DframeworkVersion=4.1.1
cd hello-inertia/src/main/webui
npm install && npm run build && npm run build:ssr   # NOT `npm ci`: starters ship no lockfile
cd ../../.. && ./mvnw -B -DskipTests package
# terminal 1: (cd src/main/webui && node dist-ssr/ssr.js)   # sidecar :13714
# terminal 2: INERTIA_SSR_ENABLED=true java -jar target/hello-inertia-*.jar
cd <repo>/e2e
E2E_SSR_URL=http://localhost:8080 npx playwright test --config playwright.config.ts \
  --reporter=line --workers=1 ssr-contracts.spec.ts -g "server-rendered|hydrates"
# stop the sidecar, keep the app, then:
E2E_SSR_URL=http://localhost:8080 npx playwright test --config playwright.config.ts \
  --reporter=line --workers=1 ssr-contracts.spec.ts -g "fallback"
```

Expected text markers: `Hello Inertia powered by` (visible even with
JavaScript disabled = server-rendered proof) and `Powered by Spring Boot`
(or `Quarkus`). The `fallback` case proves CSR still renders with the
sidecar down (SSR is never fatal).

### 5. SSR through Reactive Routes (E2E-09 reactive cells)

The SSR Java path (`SsrHandler` + sidecar contract) is transport-independent,
but the matrix proves it per transport. For a Quarkus starter, add a
throwaway `@Route` twin of the Welcome page (E2E fixture only, never part of
the archetype) and run the same suite with `E2E_SSR_PATH`:

```java
// RxWelcomeRoute.java (TEMP fixture in the generated starter;
// same package as WelcomeController, same Welcome props)
import java.util.Map;
import io.github.diovamny.quarkus.inertia.api.Inertia;
import io.quarkus.vertx.web.Route;
import io.smallrye.common.annotation.Blocking;
import io.smallrye.mutiny.Uni;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

public class RxWelcomeRoute {
    @Inject
    Inertia inertia;

    @ConfigProperty(name = "app.name", defaultValue = "Hello Inertia")
    String appName;

    @Route(path = "/ssr-rx", methods = Route.HttpMethod.GET)
    @Blocking
    public Uni<Object> welcome() {
        return inertia.render("Welcome", Map.of(
            "appName", appName,
            "framework", "Quarkus",
            "frameworkVersion", "3.40.1.2",
            "inertiaUrl", "https://inertiajs.com/"));
    }
}
```

```bash
# + quarkus-reactive-routes dependency in the generated pom, then:
./mvnw -B -DskipTests package
# terminal 1: (cd src/main/webui && node dist-ssr/ssr.js)
# terminal 2: INERTIA_SSR_ENABLED=true java -jar target/quarkus-app/quarkus-run.jar
cd <repo>/e2e
E2E_SSR_URL=http://localhost:8080 E2E_SSR_PATH=/ssr-rx npx playwright test \
  --config playwright.config.ts --reporter=line --workers=1 ssr-contracts.spec.ts \
  -g "server-rendered|hydrates"
# stop the sidecar, keep the app, then the fallback case with the same env
```

This proves render + hydration + fallback through `@Route`, closing the
reactive SSR cells with the same assertions as the REST ones.
