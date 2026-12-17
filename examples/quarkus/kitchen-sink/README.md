# Quarkus Kitchen Sink

Feature-complete **Quarkus 3.40.1.2** application using the local
**quarkus-inertia 0.0.8** (`io.github.diovamny.quarkus.inertia:quarkus-inertia:0.0.8`
+ `inertia-core:0.0.8`) with the Vue 3 client of Inertia v3
(`@inertiajs/vue3@3.11.0`).

One page per adapter feature, so every protocol behavior can be exercised and
observed in a real browser.

## Requirements

- JDK 21
- Maven 3.9+
- Node v24.21.0 / npm (only needed to rebuild the frontend)

## Commands

```bash
# 1. Install the library from the repository root
mvn -q install -DskipTests

# 2. Frontend (only if the sources under src/main/webui change)
cd src/main/webui
npm install
npm run build           # writes into target/classes/META-INF/resources/assets
npm run build:ssr       # writes dist-ssr/ for the SSR sidecar

# 3. Tests
mvn verify

# 4. Run
mvn quarkus:dev         # http://localhost:8081
# or
java -jar target/quarkus-app/quarkus-run.jar
```

`npm run ssr` starts the sidecar on port 13714; run it together with the app and
set `inertia.ssr-enabled=true` for server-side rendering.

## What this example demonstrates

| Feature | Page |
| --- | --- |
| Deferred props, groups, `router.reloadOnly` | `/deferred` |
| Optional props (`Optional` wrappers) | `/optional` |
| `merge`, `prepend`, `deepMerge`, `matchOn` | `/merge`, `/scroll` |
| Infinite scroll with `matchOn` identity | `/scroll` |
| `preserveBigIntegers` over the 2⁵³ boundary | `/bigint` |
| Once props and `X-Inertia-Except-Once-Props` | `/once`, `/once-custom` |
| Flash data and validation errors | `/flash`, `/forms` |
| Version conflict (409 + `X-Inertia-Location`) | `/version` |
| Precognition (valid → 204, invalid → 422) | `/forms` |
| History flags and fragments | `/headed`, `/preserve-fragment` |
| SSR with sidecar and CSR fallback | `/` |

## Live Props

The demo integrates `quarkus-inertia`'s server-side live-prop publisher: a
mutating action publishes the event and subscribed transports update without a
reload. The `BroadcastChannel` variant of the browser test is a **simulation**
and is labelled as such; the real broker is behind `LivePropPublisher` and needs
a running broker to be exercised.

## Structure

```
src/main/java/com/example/kitchensink/   one resource per feature
src/main/resources/                      root template + static assets
src/main/webui/                          Vue 3 client (Vite + TypeScript)
src/test/java/                           REST Assured and unit tests
```

See [`docs/testing-guide.md`](../../../docs/testing-guide.md) for asserting these
features from a test, and
[`docs/ssr-runtime-evidence.md`](../../../docs/ssr-runtime-evidence.md) for what
is proven locally versus in CI.
