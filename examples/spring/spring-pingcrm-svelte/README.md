# PingCRM Svelte (Spring Boot)

Port of the official [inertiajs/pingcrm](https://github.com/inertiajs/pingcrm)
demo built with **Spring Boot 4.1.0**, the local **spring-inertia 0.0.8**
(`io.github.diovamny.spring:spring-inertia:0.0.8` + `inertia-core:0.0.8`) and the
Svelte 5 client of Inertia v3 (`@inertiajs/svelte@3.11.0`).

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

# 3. Backend: tests + package
mvn verify

# 4. Run
mvn spring-boot:run    # http://localhost:8181
# or
java -jar target/spring-pingcrm-svelte-0.0.8.jar
```

This app listens on port **8181** by default so it can run next to the other
Spring demos without a conflict.

## What this example demonstrates

- **Svelte 5 client** of Inertia v3 (`@inertiajs/svelte`): the same page
  components as the React build, adapted to Svelte 5 runes.
- **Progressive enhancement**: forms keep server-side validation on
  `303`/`302` redirects while the client shows inline errors.
- **History flags**: `encryptHistory`, `clearHistory` and `preserveFragment`
  from the same server options as the other demos.
- **Scroll and merge parity** with the React/Vue builds.

## Structure

```
src/main/java/com/example/pingcrm/   Spring controllers and services
src/main/webui/                      Svelte client (Vite + TypeScript)
src/test/java/                       Integration tests
```

See [`docs/testing-guide.md`](../../../docs/testing-guide.md) for asserting
Inertia responses here, and [`docs/migration.md`](../../../docs/migration.md)
for the migration notes that apply to this app.
