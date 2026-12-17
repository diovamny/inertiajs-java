# PingCRM Svelte (Quarkus)

Port of the official [inertiajs/pingcrm](https://github.com/inertiajs/pingcrm)
demo built with **Quarkus 3.40.1.2**, the local **quarkus-inertia 0.0.8**
(`io.github.diovamny.quarkus.inertia:quarkus-inertia:0.0.8` +
`inertia-core:0.0.8`, plus `quarkus-inertia-security:0.0.8`) and the Svelte 5
client of Inertia v3 (`@inertiajs/svelte@3.11.0`).

## Requirements

- JDK 21
- Maven 3.9+
- Node v24.21.0 / npm (only needed to rebuild the frontend)

## Credentials

| User               | Password | Role  |
| ------------------ | -------- | ----- |
| johndoe@example.com | secret   | owner |

## Commands

```bash
# 1. Install the library from the repository root
mvn -q install -DskipTests

# 2. Frontend (only if the sources under src/main/webui change)
cd src/main/webui
npm install
npm run build          # writes into target/classes/META-INF/resources/assets

# 3. Tests
mvn verify

# 4. Run
mvn quarkus:dev        # http://localhost:8082
# or
java -jar target/quarkus-app/quarkus-run.jar
```

This app listens on port **8082** by default so it can run next to the other
Quarkus demos without a conflict.

## What this example demonstrates

- **Svelte 5 client** of Inertia v3 on the **Quarkus REST** transport.
- **Progressive enhancement**: forms keep server-side validation on
  `303`/`302` redirects while the client shows inline errors.
- **History flags**: `encryptHistory`, `clearHistory` and `preserveFragment`
  from the same server options as the other demos.
- **Scroll and merge parity** with the React/Vue builds.

## Structure

```
src/main/java/com/example/pingcrm/   Quarkus resources and services
src/main/webui/                      Svelte client (Vite)
src/test/java/                       REST Assured and unit tests
```

See [`docs/testing-guide.md`](../../../docs/testing-guide.md) for asserting
Inertia responses here, and [`docs/migration.md`](../../../docs/migration.md) for
the migration notes that apply to this app.
