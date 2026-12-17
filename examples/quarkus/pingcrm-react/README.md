# PingCRM React (Quarkus)

Port of the official [inertiajs/pingcrm](https://github.com/inertiajs/pingcrm)
demo built with **Quarkus 3.40.1.2**, the local **quarkus-inertia 0.0.8**
(`io.github.diovamny.quarkus.inertia:quarkus-inertia:0.0.8` +
`inertia-core:0.0.8`, plus `quarkus-inertia-security:0.0.8`) and the React 19
client of Inertia v3 (`@inertiajs/react@3.11.0`).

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
npm run build:ssr      # writes dist-ssr/ for the SSR sidecar

# 3. Tests
mvn verify

# 4. Run
mvn quarkus:dev        # http://localhost:8080
# or
java -jar target/quarkus-app/quarkus-run.jar
```

`npm run ssr` starts the sidecar on port 13714; run it together with the app and
set `inertia.ssr-enabled=true` for server-side rendering.

This app listens on port **8080** by default so it can run next to the other
Quarkus demos without a conflict.

## What this example demonstrates

- **React 19 client** of Inertia v3 on the **Quarkus REST** transport.
- **SSR** through the Inertia React adapter, with the sidecar contract of
  `quarkus-inertia`.
- **Scroll + merge parity** with the Vue build of the same app.
- **BigInt boundary**: the report page serializes values across
  2⁵³ − 1 / 2⁵³ / 2⁵³ + 1 so the exact digits survive
  `preserveBigIntegers`.

## Structure

```
src/main/java/com/example/pingcrm/   Quarkus resources and services
src/main/webui/                      React client (Vite + TypeScript)
src/test/java/                       REST Assured and unit tests
```

See [`docs/testing-guide.md`](../../../docs/testing-guide.md) for asserting
Inertia responses here, and [`docs/migration.md`](../../../docs/migration.md) for
the migration notes that apply to this app.
