# Quarkus Demo App

Minimal **Quarkus 3.40.1.2** application using the local **quarkus-inertia
0.0.8** (`io.github.diovamny.quarkus.inertia:quarkus-inertia:0.0.8` +
`inertia-core:0.0.8`) with the Vue 3 client of Inertia v3
(`@inertiajs/vue3@3.11.0`).

It is the smallest end-to-end reference of the adapter: one page, one
controller, the full request/response cycle (first HTML visit, Inertia JSON
visits, partial reloads and deferred props).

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
npm run build          # writes into src/main/resources/META-INF/resources/assets

# 3. Tests
mvn verify

# 4. Run
mvn quarkus:dev        # http://localhost:8081
# or
java -jar target/quarkus-app/quarkus-run.jar
```

Dev mode on port **8081** so it can run next to the other Quarkus demos.

## What this example demonstrates

- **Quarkus REST transport**: `Inertia` injected into a JAX-RS resource,
  returning `Uni<Object>`.
- **First visit + JSON visits**: the same page object served as the v3 HTML
  bootstrap or as `X-Inertia` JSON.
- **Shared props** through `SharedDataRegistry`, and **Flash data** with the
  0.0.8 separation between `page.flash` and `page.props.errors`.

## Structure

```
src/main/java/com/example/demo/    the resource
src/main/resources/                root template + assets
src/main/webui/                    Vue 3 client (Vite)
```

See [`docs/testing-guide.md`](../../../docs/testing-guide.md) for asserting
Inertia responses here, and [`docs/migration.md`](../../../docs/migration.md)
for the migration notes that apply to this app.
