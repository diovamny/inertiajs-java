# Roadmap

Public, verifiable direction for the Inertia.js Java adapters. Items are done
only when CI evidence exists; see [protocol compatibility](docs/protocol-compatibility.md)
and [compatibility policy](docs/COMPATIBILITY_POLICY.md).

## Now (0.0.7 — release branch `release-0.0.7`)

- Unified CSRF posture: non-Inertia state-changing requests pass through on
  Spring MVC, Quarkus REST and Quarkus Reactive; `reject-419` is opt-in.
- Page-size early warning (`inertia.page-size-warning-bytes`), Micrometer
  metrics and dev `X-Inertia-Page-Bytes` headers.
- v3-only compatibility banner and client migration guide; legacy `<div data-page>`
  templates fail fast at render time with `InertiaLegacyTemplateException`.
- JPA prop guardrails: `inertia.guardrails.jpa.mode=warn|error|disabled` on both
  adapters, with `[INERTIA-JPA-001]` diagnostics, fail-fast mode and an OSIV
  startup warning in Spring. `inertia-core` remains JPA-agnostic.
- Props security guide with records, projections and `ProvidesInertiaProperties` patterns.
- Precognition conformance section (`PROTO-PRE-01..06`) in the generated matrix,
  plus complete Spring Boot and Quarkus examples in the adapter guides.
- Live Props Playwright contracts now run unmodified on all nine client ×
  transport cells: Vue/React/Svelte × Spring MVC, Quarkus REST and Quarkus
  Reactive, using public probe fixtures for React and Svelte.
- C100 contract count is 79/79 and I100 interop count is 99/99 after adding the
  Precognition rows, the Live Props E2E cells and the v3.11 rows.
- v3.11 interoperability: `serverHead` now publishes escaped HTML strings with
  `data-inertia` keys; `QUERY` redirects normalize to 303; `X-Socket-Id` is
  captured; Live Props add `encrypted-private` channels and parameterized names.
- Release gate: CI and Native Image checks must be green for the exact commit
  SHA before `release.yml` may publish; release builds no longer skip tests.
- Quarkus JaCoCo floor raised to Spring parity: 70% (measured 74.11%) after
  adding pure unit coverage for CDI-invisible classes (`InertiaPage`,
  `ResponseProcessor`, `HtmlRenderer`, `DefaultVersionProvider`, `InertiaImpl`).
  PIT floors held at 45% mutation / 65% line; targeted PIT on the five largest
  previously-uncovered classes reached 65% mutation / 95% line with genuine
  unit tests. The full-module PIT gate is a CI job, not a local one: mutation
  analysis alone exceeded 4 h on a developer workstation even with
  `@QuarkusTest` classes excluded, because every mutant runs against
  Quarkus-instrumented classes that boot the container in each minion.
  `@QuarkusTest` classes additionally stay out of the PIT suite because
  including them multiplies container boots and surfaces tests that fail
  without mutation (not a green suite, which PIT requires). This is a
  runtime/CI cost decision, not a technical impossibility — PIT 1.17.4 and
  1.25.9 do load Quarkus classes inside minions.
- `0.0.7` is a pre-1.0 stabilization release: `1.0.0` only after the full
  v3.11 remediation plan is closed and verified.
- Publish `0.0.7` to Maven Central (namespace `io.github.diovamny`) with signed
  artifacts and `META-INF/LICENSE`. Version single source: `version.properties`
  (`project.version=0.0.7`); `node scripts/check-versions.mjs` fails the build
  on any mismatch (pom, README, CHANGELOG, ROADMAP, archetypes, examples).

## Previous (0.0.6 — release branch `release-0.0.6`)

- Inertia.js client `3.11.0` (core/vue3/react/svelte) + official SSR (`createServer`).
- Live Props (`Inertia::live`): wire contract (`liveProps`), public/private/presence channels,
  events, throttle and `defer().live()` composition with partial reload resolution on all 3 transports.
- Quarkus `3.40.1.2` LTS default with verified dual compatibility `3.39.2`; Spring Boot `4.1.1` in POMs and CI.
- Vert.x session auto-provisioned in Quarkus (`inertia.session.enabled`) for zero-config flash and session CSRF.
- In-memory `Contact` CRUD across all 6 starters (Vue/React/Svelte × Spring/Quarkus) with MockMvc/RestAssured tests and CI smoke.
- `BigIntSerializer` opt-in (`inertia.bigint-enabled`) and TCK regression `PROTO-BigInt-01/02`, `PROTO-Version-History-01`.
- ADR formal exclusion of DevTools Server Protocol ([ADR 007](docs/adr/007-devtools-exclusion.md)).
- Published `0.0.6` to Maven Central (namespace `io.github.diovamny`).

## Previous (0.0.5 — release branch `release-0.0.5`)

- v3-only scope (no `2.x` client, no legacy `<div data-page>` mode): Spring Boot 4.1 /
  Quarkus 3.39 / Java 21 baseline green on **3 transports** (Spring MVC,
  Quarkus REST, Quarkus Reactive Routes): unit suites, TCK on 3 stacks,
  kitchen-sink demos, Playwright E2E, archetype generation.
- Published `0.0.5` to Maven Central (namespace `io.github.diovamny`).
- Compatibility policy, frozen baseline snapshot, honest matrix.
