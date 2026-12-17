# PingCRM React (Spring Boot)

Port of the official [inertiajs/pingcrm](https://github.com/inertiajs/pingcrm)
demo built with **Spring Boot 4.1.0**, the local **spring-inertia 0.0.8**
(`io.github.diovamny.spring:spring-inertia:0.0.8` + `inertia-core:0.0.8`) and the
React 19 client of Inertia v3 (`@inertiajs/react@3.11.0`).

## Requirements

- JDK 21
- Maven 3.9+
- Node v24.21.0 (pinned by `frontend-maven-plugin`; only needed to rebuild the
  frontend)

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
npm run build          # writes into target/classes/static/assets
npm run build:ssr      # writes dist-ssr/ for the SSR sidecar

# 3. Backend: tests + package
mvn verify

# 4. Run
mvn spring-boot:run    # http://localhost:8080
# or
java -jar target/spring-pingcrm-react-0.0.8.jar
```

`npm run ssr` starts the sidecar on port 13714; run it together with the app and
set `inertia.ssr-enabled=true` to get server-side rendering.

## What this example demonstrates

- **React 19 client** of Inertia v3: `router`, `useForm`, `Deferred`,
  `WhenVisible` and the `InfiniteScroll` helpers.
- **SSR** through the Inertia React adapter, with the sidecar contract of
  `spring-inertia`.
- **Scroll + merge parity** with the Vue build: `infiniteScroll`,
  `merge('contacts')` and `matchOn('id')` behave identically.
- **BigInt boundary**: the report page serializes values across
  2⁵³ − 1 / 2⁵³ / 2⁵³ + 1 so the exact digits survive
  `preserveBigIntegers`.

## Structure

```
src/main/java/com/example/pingcrm/   Spring controllers and services
src/main/webui/                      React client (Vite + TypeScript)
src/test/java/                       Integration tests
```

See [`docs/testing-guide.md`](../../../docs/testing-guide.md) for how to assert
Inertia responses in this example, and
[`docs/migration.md`](../../../docs/migration.md) for the migration notes
that apply to this app.
