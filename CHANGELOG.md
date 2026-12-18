# Changelog

## Unreleased

### Fixed

- **Evidence gate wiring.** CI now passes `specs/evidence-contract.json` to the
  conformance generator: 11 real Playwright test titles are explicitly linked to
  scenario/case/route/version, while client/transport still come from the
  artifact-to-cell map. Without it the gate reported 108 `MISSING_BROWSER_LINK`
  errors despite every browser suite passing. The single planned row
  `E01-BROWSER-CLOSURE` is explicitly deferred (`not_applicable` with a
  per-transport justification); real E2E cells still require PASS plus a linked
  assertion, and all five E02 negative tests still block success.
- **Kitchen-sink Quarkus flash assertion** (found by monitoring the CI run of
  `a270325`): `PrecognitionQuarkusTest.finalSubmitValidReturnsMessage` read
  `"props.message"` for a value `inertia.back().with("message", ...)` puts in
  the flash store, i.e. `page.flash.message` under H03. Fixed; the module is
  9/9 green.
- **`ssr-hydration.spec.ts` executed for the first time** against a generated
  starter on the reactive route: 3/3 with the sidecar up, 1/1 with it down
  (usable CSR shell), and `ssr-contracts.spec.ts -g
  "server-rendered|hydrates"` 2/2. Previously the spec had only been listed,
  never run.
- **SSR reactive fixture injection is indentation-independent.** The CI step
  that adds `quarkus-reactive-routes` to the generated starter searched for a
  literal 4-space `</dependencies>` tag; the archetype plugin re-indents the
  generated POM, so the step aborted. It now matches the closing tag with its
  actual indentation and injects before the last dependency block.
- **Invalid conformance reference removed.** `specs/inertia-v3-compliance.yaml`
  listed `BigIntReactiveRouteResource` (a JAX-RS resource under test, not a test
  class) as a mandatory reference for PROTO-060/061/062, which the evidence
  generator rightly rejects. Removed; the existing reactive test classes cover
  those cells.
- **Stale contract tests in the shipped starters and demos (found by the third
  CI run).** The archetype `ContactsControllerTest` /
  `ContactsResourceTest` and four example suites still asserted flash data and
  old input under `page.props` (`$.props.success`, `$.props.old.email`,
  `"props.success"`, `"props.input.email"`), which H03 moved to `page.flash`.
  They now assert the flash section; validation errors remain in
  `page.props.errors`. Verified by generating the starters from the archetypes
  and running them (8/8 each) and by running the affected example suites
  (spring-pingcrm 29/29, quarkus pingcrm and pingcrm-react 26/26, demo-app
  86/86).
- **Stale contract tests for H03/H06 (found by the first CI run of this
  plan).** Six pre-existing tests still asserted the pre-change behaviour and
  failed the `unit-and-quality` leg on both JDK legs: the two security adapters
  expected a CSRF flash message mirrored into `page.props` instead of
  `page.flash` (`InertiaSpringSecurityTest`,
  `InertiaQuarkusSecurityTest`), `ResponseProcessorUnitTest` and
  `ResponseProcessorCoverageUnitTest` expected a relative conflict URL and a
  prefetch exemption that H06 removed (both now `409`, absolute
  `X-Inertia-Location`), and `InertiaResponseDecoratorUnitTest` verified
  `FlashStore.putAll` instead of the `restore` that H03 introduced. No product
  behaviour changed; only the expectations were corrected.
- **H01 — Spring response scope.** `InertiaFilter` only wraps and posts
  processes responses that carry an explicit Inertia (`X-Inertia`) or
  Precognition signal: conventional `POST`/`HEAD`/`OPTIONS`/`204`, downloads,
  SSE and plain REST responses keep their status and headers, are never
  buffered in memory and never gain a spurious `Location`/`303`. `Vary`
  handling stays additive (previous values preserved), redirect
  normalization only runs on real redirects and never re-classifies a
  response already carrying `X-Inertia-Location`/`X-Inertia-Redirect`.
- **H03 — flash, errors and props separated.** Flashed messages are delivered
  only in `page.flash` and validation errors only in `page.props.errors`;
  the flat legacy mirror in `page.props` is now opt-in
  (`inertia.flash-mirror-props`, off by default). The shared split lives in
  `core.protocol.FlashPolicy`; `FlashStore` gained `peek`/`restore`/`forget`
  so a snapshot restored for a bodyless response no longer clobbers flash
  written afterwards. Flash allowlists never drop validation errors.
- **H08 — empty errors are permanent.** `errors: {}` is serialized and
  survives partial reloads of unrelated props; an explicit page value keeps
  precedence over request-scoped validation errors.
- **H02 — local wins over shared by key presence.** Both adapters resolve
  collisions by presence (a declared local key wins even when `null`);
  `Map.copyOf`-style null rejection removed from the Quarkus shared registry;
  `page.sharedProps` lists only public shared roots; shared providers that
  declare their keys (`core.spi.KeyedSharedProvider`) are skipped entirely
  when every key is already declared locally.
- **H04 — one partial decision per visit.** Spring's deferred collection no
  longer re-derives "partial" by comparing the request header to itself, so
  a request for component A rendering B announces B's deferred props instead
  of running A's resolvers. Providers now receive the resolved component.
- **H05/H09 — selection before resolution.** A per-request
  `core.protocol.PropPathMapper` translates `only`/`except`/`reset`/
  `except-once` paths (including dotted numeric paths and custom once keys)
  from client camelCase to internal names before any provider runs, so
  nested paths select their root and camelCase headers resolve exactly once.
  Known collisions such as `sales_total`/`salesTotal` are detected before
  resolution. Path selection is shared by providers, optional and deferred
  props in both adapters.
- **H06 — absolute conflict target and version modes.** The version conflict
  answers `409` with `X-Inertia-Location` built as an absolute public URL
  (`inertia.server-origin` or the request origin, respecting trusted
  proxies) plus the original path and raw query. `page.url` itself stays
  request-relative. A stale prefetch also answers `409` and the client
  decides what to do in the background; non-GET requests never `409`.
  `VersionPolicy` no longer has a blanket prefetch exemption, and
  compatible/strict modes are preserved for absent client versions
  (`inertia.version-require-client-header`). The TCK runner gained
  `xInertiaLocationEndsWith`/`xInertiaLocationAbsolute` assertions, and the
  e2e expectations are built from the public origin under test.
- **H07 — value, absence and failure are now distinct.** A prop that resolves
  to `null` is emitted with a `null` value instead of being reported as
  "rescued"; only a failure is omitted from the payload, reported once to the
  server log and listed in `page.rescuedProps`. Without an explicit
  `inertia.rescue(key)` declaration the failure propagates to the framework
  error handler instead of silently substituting `null`. Quarkus additionally
  distinguishes a valid null emission from a recovered exception, and a
  cancelled subscription never produces a value or a rescue record.
- **H10 — once props are evaluated only when needed.**
  `X-Inertia-Except-Once-Props` is read before any `Supplier`/`Uni`/provider
  runs, so an already-seen once prop costs zero provider invocations while
  its tracking metadata is still emitted. On a matching partial reload the
  suppression is ignored for the selected key (so it resolves exactly once),
  `except` wins when a key appears in both lists, and Quarkus aligns with
  Spring when the request only sends `except`.

### Added

- **A02 — BigInt boundaries and merge/scroll parity evidence.** Verified that
  the exact digits of every integer across the JavaScript-safe boundary
  (2⁵³ − 1, 2⁵³, 2⁵³ + 1 and their negatives, `Long.MAX_VALUE`, wide
  `BigInteger` values) reach the client unchanged in lists, nested maps,
  flash and the initial HTML bootstrap on Spring MVC and Quarkus Reactive
  Routes, with safe integers staying plain numbers and no rounded plain
  form of a wrapped value leaking through; and that scroll pages preserve
  list identity across successive pages (`matchOn`), so a repeated item
  updates in place instead of duplicating an entry, while a reset drops
  the merge/match labels and flags `scrollProps.<key>.reset` so the client
  replaces the whole list.
- **A03 — SSR failure parity.** The Quarkus reactive SSR client now records
  sidecar failures on its circuit breaker (it previously never opened, so an
  unavailable sidecar was called on every request while the Spring adapter
  failed fast), and a non-2xx sidecar status is carried on the exception so
  both adapters classify it as `error-status` instead of `unknown`.
- **A03.3 — SSR cache identity.** Both renderers now key the SSR cache by
  `(page JSON, identity context)` instead of page JSON alone. The identity is
  the hashed session id plus the locale; the asset version and the flash
  payload already travel in the page JSON, so a deploy or a new flash message
  also changes the key. `SsrCachePolicy.NO_CACHE` bypasses the cache entirely.
  This fixes a real cross-user leak: the identity was computed but never read,
  so two sessions could receive each other's server-rendered HTML.
- **A03.5 — SSR diagnostics stay server-side.** `browserApi` and
  `sourceLocation` are typed in core and parsed by both adapters (Quarkus
  previously ignored them); they are logged on the server and never reach the
  HTML or `data-page`.
- **A03.1 — SSR hydration is wired, not just written.** `e2e/ssr-hydration.spec.ts`
  now runs inside the `ssr-e2e` CI job (once per framework via
  `E2E_SSR_FRAMEWORK`, plus the reactive `/ssr-rx` cell, and with the sidecar
  down for the A03.2 fallback case). Until that job runs on a pushed SHA its
  result is `not_run`, never `passed`.
- **A03.4 — native metrics gate.** `scripts/probe-native-metrics.mjs` measures
  p50/p95/p99 latency, peak RSS and binary size under one fixed load and fails
  closed on a missing URL, a non-positive request count, an unreachable
  warm-up or any non-2xx response; the native CI jobs attach its JSON record.
  The numbers are produced in CI, not in this checkout.
- **A04 — flash, HTML and big-int utilities.** `forgetFlashed(String... keys)`
  on both adapters removes named flash values, keeps the others and never
  touches validation errors; `InertiaPage.fromHtml(...)` parses the v3
  bootstrap script tag through the new `core.testing.HtmlBootstrap` so an
  initial HTML visit is asserted exactly like its JSON twin; and
  `assertBigIntProp` / `assertPropIsNull` back the distinction between an
  absent key, an explicit `null` and a `$bigint` marker whose digits must
  survive unrounded.
- **A01 — Live Props publisher contract.** `core.model.LivePropEvent`
  (typed channel + event + JSON-compatible payload + `exceptSocketId`) with
  `core.spi.LivePropPublisher`, `LivePropSubscriber` and
  `LivePropAuthorizer`, plus the dependency-free reference
  `core.spi.local.LocalLivePropPublisher` (in-JVM multicast with per-channel
  filtering, per-connection authorization for non-public channels,
  `X-Socket-Id` exclusion and unsubscribe-on-unmount). The core requires no
  Redis/Pusher/Kafka and no WebSocket server; Spring registers the reference
  publisher automatically when no other `LivePropPublisher` bean exists.
  The browser proof in `e2e/live-props-broker.spec.ts` is now explicitly
  labelled a simulation, so the `live_props_broker_e2e_claim` release gate
  remains `false`.
- `core.protocol.FlashPolicy`, `core.protocol.PublicUrl`,
  `core.protocol.PropPathMapper` and `core.spi.KeyedSharedProvider`.
- `inertia.server-origin` and `inertia.flash-mirror-props` on both adapters.
- `clearVersion()` to disable asset-version tracking per visit
  (`setVersion(null)` behaves the same).

## 0.0.8

### Fixed

- Fail-closed `UrlIdentity`: scheme-relative (`//host`), backslash, control/whitespace,
  malformed and non-HTTP(S) destinations are rejected; only validated absolute
  HTTP(S) externals follow the `409 + X-Inertia-Location` flow.
- Redirect precedence for Inertia requests: external destination first, then `301/302 → 303`
  for `PUT/PATCH/DELETE/QUERY`, then same-origin fragments; `307/308` stay intact.
- Flash is preserved through version-mismatch `409`, `304`, `location()` and empty `200`
  responses after a drained snapshot, with per-transport regression tests.
- Spring `ErrorResponseFactory` only forces Inertia JSON/headers for Inertia requests;
  non-Inertia requests keep standard negotiation. The server version comes from
  `VersionProvider`, never from the client `X-Inertia-Version` header.
- Partial filtering inside Java `List`/arrays keeps length and stable indices with an
  explicit `SKIP` placeholder (real `null` values are preserved); primitive arrays are
  materialized safely; `except` and `AlwaysProp` behave consistently at depth.
- Root documentation dependency audit reduced from 6 findings (2 low, 3 moderate,
  1 high) to 0 via patched transitive overrides (`vite@6.4.6`, `katex@0.19.1`);
  docs build, Mermaid smoke check and a 38-page browser crawl verified.

### Changed

- `HttpMethodSemantics`: `QUERY` is safe/idempotent and excluded from `isStateChanging`;
  it still participates in `requiresSeeOther` and validation-carrying rules per RFC 10008.
- Live Props share one `LivePropSelection`; `live` combined with `merge`, `prepend`,
  `deepMerge`, `matchOn`, `mergeable/applyMergePlan` or `scroll` is rejected in both
  call orders (`live + deferred` remains valid).
- `LiveChannel` accepts the four standard types plus non-empty custom types and optional
  JSON-safe `params`; `LivePropListener`/`LivePropMetadata` validate channels, events and
  resolvers with defensive immutable copies.
- Metadata: lazy `optional(...)` suppliers, `except-once` only on full navigation,
  Laravel `3.8.0`-aligned `liveProps` on partial reloads, `camelizeProps` path mapping,
  optional strict `VersionPolicy`, and dotted/indexed `InertiaPage.hasProp` in both adapters.

### Added

- BigInt evidence for Quarkus Reactive, closing the three-transport C100 gap.
- C100/I100 conformance matrix and release-gate wiring with fail-closed handling of
  skipped/not-run cells and explicit `N/A` rationale; the real per-SHA report remains
  a release gate, not a completed artifact.
- Upstream adapter baseline (Laravel `3.8.0`, Rails `3.24.0`, `@inertiajs/* 3.11.0`),
  `docs/OFFICIAL_READINESS.md` and `docs/release-0.0.8-evidence.md`.
- Reproducible version gates: strict `release-0.0.8` branch grammar, current-version
  reference guard, and `docs/release-gates.yml` validated by `verify:metadata`.
- Report-derived release evidence pipeline: `generate-conformance-evidence`,
  `verify:conformance-evidence`, `verify:e2e-matrix`, `verify:pit-floors`,
  `E2E-10` browser spec + nine matrix cells, always-uploaded Playwright/JUnit
  artifacts, and a `Conformance evidence` job that fails closed on missing,
  skipped or failed cells.

### Notes

- Live Props server-to-broker E2E is not claimed in `0.0.8`
  (`live_props_broker_e2e_claim: false`); the typed API and wire metadata are covered by
  unit/wire tests and the broker/publisher remain application responsibilities.
- DevTools Server Protocol remains out of scope (ADR 007).

## 0.0.7

### Added

- Unified CSRF posture: non-Inertia state-changing requests pass through on
  Spring MVC, Quarkus REST and Quarkus Reactive; `reject-419` is opt-in.
- Page-size early warning (`inertia.page-size-warning-bytes`), Micrometer
  metrics and dev `X-Inertia-Page-Bytes` headers.
- v3-only compatibility banner and a client migration guide for v1/v2 apps;
  legacy `<div data-page>` templates fail fast at render time.
- JPA prop guardrails: `inertia.guardrails.jpa.mode=warn|error|disabled` on both
  adapters, with `[INERTIA-JPA-001]` diagnostics, fail-fast mode and an OSIV
  startup warning in Spring. `inertia-core` stays JPA-agnostic.
- Props security guide with records, projections and
  `ProvidesInertiaProperties` patterns.
- Precognition conformance section (`PROTO-PRE-01..06`) in the generated matrix,
  plus complete Spring Boot and Quarkus examples in the adapter guides.
- Live Props Playwright contracts now run unmodified on all nine client ×
  transport cells: Vue/React/Svelte × Spring MVC, Quarkus REST and Quarkus
  Reactive, using public probe fixtures for React and Svelte.
- v3.11 interoperability: `serverHead` string payloads with `data-inertia`,
  `QUERY` 303 normalization, `X-Socket-Id` capture, `encrypted-private` channels
  and parameterized channel names. Playwright now certifies `serverHead` on the
  Vue, React and Svelte official clients, plus a broker-driven Live Props
  partial reload with no manual client call.

### Changed

- C100 contract count is 79/79 and I100 interop count is 99/99 after adding the
  Precognition rows, the seven new Live Props E2E cells and the v3.11 rows.
- CI and Native Image Tests trigger on `release-*` branches and tags; the
  release workflow requires green checks for the exact commit SHA and no longer
  deploys with `-DskipTests`.
- Quarkus JaCoCo floor raised to Spring parity: 70% (measured 74.11%, from
  58%) backed by pure unit tests for `InertiaPage`, `ResponseProcessor`,
  `HtmlRenderer`, `DefaultVersionProvider` and `InertiaImpl`. PIT floors held
  at 45% mutation / 65% line; targeted PIT on the five largest uncovered
  classes reached 65% mutation / 95% line. The full-module PIT gate was
  executed and passed in CI at the same floors. `@QuarkusTest` classes remain
  excluded for runtime/CI cost, not technical impossibility.

### Fixed

- JPA guardrail now runs in Quarkus after supplier and live-prop resolution,
  matching Spring. Recursive mode detects nested entities, uses canonical JPA
  annotations and typed Hibernate interfaces, and never iterates uninitialized
  `PersistentCollection` values.
- `inertia.clear-history` is documented and tested as a shared Spring/Quarkus
  property; the per-request API (`setClearHistory` / `clearHistory`) overrides
  the global value. Both adapters serialize the history flags as explicit
  booleans.

## 0.0.6

### Added

- **Live Props** (`Inertia::live`): contrato wire y resolución en tiempo real
  con canales (public/private/presence), eventos y throttle configurable.
  `PageObject` gana el componente #20 `liveProps` con el modelo wire puro
  `LiveChannel`/`LivePropListener`/`LivePropMetadata` en `inertia-core` (sin
  `Supplier` en el JSON y omitido cuando está vacío). API en Spring
  (`Supplier<Object>`) y Quarkus REST/Reactive (`Supplier<Uni<Object>>`), con
  evaluación en visita completa, resolución perezosa en partials
  (`X-Inertia-Partial-Data`) y composición `defer().live()` que emite la clave
  en `deferredProps` y `liveProps`.
- TCK `11-live-props.yaml` (6 casos: wire, canales público/privado/presence,
  partial, lazy y composición defer+live) verde en Spring MVC, Quarkus REST y
  Quarkus Reactive; `LivePropsSpringIntegrationTest`,
  `LivePropsQuarkusTest`, `LivePropsReactiveQuarkusTest` y aislamiento en
  `ReactiveStressTest`.
- E2E Live Props (`e2e/live-props-contracts.spec.ts`, LP-01..LP-04 + prueba de
  navegador simulate/re-render) verde contra los kitchen-sinks Spring y
  Quarkus; nuevo escenario E2E-11 en `specs/e2e-compliance.yaml`.
- ADR `docs/adr/007-devtools-exclusion.md` y declaración en
  `docs/NOT_SUPPORTED.md`: el DevTools Protocol queda fuera de alcance por
  decisión arquitectónica; la inspección de red del page object sigue
  funcionando sin endpoints adicionales.
- Starter CRUD de `Contact` in-memory en los 6 arquetipos (list/create/edit/
  update/delete), `ErrorPage`, `useForm` con errores por campo, flash
  `success`, y `<parameters>true</parameters>` en los POMs generados
  (records + `@PathVariable`/`@PathParam` explícitos).
- BigInt opt-in (`inertia.bigint-enabled`, default `false`) con
  `BigIntSerializer` en `inertia-core`; TCK `PROTO-BigInt-01/02` y
  `PROTO-Version-History-01`.
- BigInt per-response opt-in: `inertia.preserveBigIntegers(true/false)` en
  ambos adaptadores (Spring facade + `InertiaRender` fluent con re-serialización
  del body; Quarkus facade), precedencia request > página > global
  (`inertia.bigint-enabled`); paridad Laravel `preserveBigIntegers()` / Rails
  `preserve_big_integers`.
- Soporte `java.math.BigInteger` en `BigIntSerializer`
  (`isUnsafe`/`encode`/`marker`) y en los módulos Jackson de ambos adaptadores.
- `PageObject` gana el componente `preserveBigIntegers` (tristate) e
  `InertiaPageResult` la factory `of(component, props, preserveBigIntegers)`.
- TCK `PROTO-BigInt-03/04/05`; matriz C100 65/65 (PROTO-060/061/062), I100
  90/90; `docs/configuration.md` con la sección "BigInt & large numbers" y guía
  de sesiones/clúster en `docs/getting-started-quarkus.md`.

### Changed

- Inertia.js client alignment: `@inertiajs/{core,vue3,react,svelte}` pinned to
  `3.11.0` (core now a direct dependency), `@inertiajs/vite` `^3.11.0`,
  TypeScript `^6.0.3`; `scripts/check-client-versions.mjs` valida los 15
  manifests y los 9 lockfiles.
- SSR oficial: los seis starters eliminan el sidecar `ssr-server.mjs` y usan
  `createServer` oficial de `@inertiajs/*/server`; `npm run build:ssr` emite
  `dist-ssr/ssr.js` y `npm run ssr` lo arranca en `:13714`.
- Quarkus `3.40.1.2` LTS como default (matrix CI dual con `3.39.2`); Spring CI
  `framework-version` alineada a `4.1.1`.
- Sesión Vert.x auto-provisionada en Quarkus (`inertia.session.enabled=true`,
  `order(-2)`): flash y CSRF por sesión funcionan sin configuración manual;
  `false` documentado con WARN de diagnóstico.
- Tests: ciclo CRUD MockMvc/RestAssured por arquetipo, tests de sesión
  auto-provisionada, gates de typecheck TS 6 y smoke CRUD en CI.

### Security

- Quarkus `3.40.1.2` como default sube Vert.x a `4.5.35`, que corrige
  CVE-2026-102460…102477 y CVE-2026-103223/103224 (CVSS >= 8) presentes en
  Vert.x <= `4.5.34`. Sin supresiones: el gate OWASP sigue fail-closed.

### Fixed

- E2E-05: las notas pendientes de `rescue` y `scroll` quedan cerradas con
  aserciones reales (rescue slot recuperado vía `X-Force-Success`; append de
  página y profundidad de scroll restaurada tras `goBack()`) verdes en Spring
  MVC y Quarkus REST.
- Documentación de DevTools Protocol: la afirmación vaga se reemplaza por una
  declaración arquitectónica precisa respaldada por el ADR 007.
- SSR: eliminado el bug UTF-8 del sidecar (`raw += chunk`) al migrar al
  servidor SSR oficial.

## 0.0.5

- M0 (P100-01): v3-only policy (`docs/COMPATIBILITY_POLICY.md`, frozen snapshot
  `specs/inertia-v3-baseline-2026-09-23.yaml`); honest matrix (PROTO-053 split
  bags vs multi-message, PROTO-054 wire vs explicit `append()`, PROTO-057
  serialization vs instant-visit behavior; Reactive as stable target, no
  experimental label at the end of the release); README/ROADMAP/NOT_SUPPORTED
  without `2.x` or `58/59`-as-certification claims; version `0.0.5` single source.
- M1 (P100-02/03): Maven Wrapper 3.9.11 (`mvnw`/`mvnw.cmd`), Enforcer
  (Java 21+/Maven 3.9+), Node `24.21.0` + npm `11.17.0` (`engines`,
  `.nvmrc`), `specs/e2e-compliance.yaml`, clean-checkout CI
  (ubuntu+windows), `npm run verify:metadata`.
- M2 (P100-04/05): core `ValidationErrors` + `withValidationErrors`/
  `withErrorMessages` (erasure-safe, ADR-003) + `inertia.validation.all-errors`
  (default `false`); TCK multi-message on 3 transports; `japicmp` MINOR.
- M3 (P100-06/07): core `MergePlan` + `MergeableBuilder` +
  `inertia.mergeable()...value()`/`applyMergePlan` (ADR-004); TCK
  `merge-nested` + child reset on 3 transports; legacy `merge()` unchanged.
- M5 (P100-10/11): core `SsrEndpointPolicy` + startup fail-fast in both
  adapters (ADR-005) + no-redirect HTTP clients + sidecar-controlled tests.
- M7 (P100-17/18): Reactive graduated to stable — 43-case TCK parity,
  `ReactiveStressTest` (8×12 concurrent), G-17-class isolation fix
  (`InertiaContextLocals` + registries + writer), `docs/reactive-parity.md`,
  nightly `reactive-stress.yml`.
- M4a (P100-08/09, part 1): Playwright + official Vue 3 client 10/10 on
  Spring (validation, bags, merge-append, instant-visit PROTO-057B first
  client proof, upload, 409, partials); matrix `60/62 verified, 8 E2E`.
  M4b (same branch, before tag): Quarkus-Vue login cells (demo Secure-cookie
  + post-login anomaly ticketed), React/Svelte fixtures, Reactive/SSR cells.
- M6-lite (P100-12/13): no moves; frozen core-decision inventory (ADR-006).
- M8 (P100-14/15/16, part 1): `verify -Pquality-gates` green (0 Checkstyle,
  SpotBugs High clean, full suites); `japicmp` 0.0.4→0.0.5 MINOR ×3;
  pitest 1.17.4 (minion still aborts on this station — report-only +
  ticket, 3 local repros); SCA fail-closed on tags (Dependency-Check
  12.1.0); SBOM aggregate post-deploy (existing step). Pre-tag gates left:
  M4b E2E cells, external review, native smoke on tag CI.
- Docs/CI (executed audit 2026-09-24): README feature table aligned with the
  generated matrix (`append()` and multi-message rows now Tested on the 3
  transports, E2E still in progress); `ssr-e2e` job uses `npm install`
  (generated starters ship no lockfile, `npm ci` fails EUSAGE); new
  Playwright runbook appended to `docs/testing-guide.md` (demos/ports,
  `--workers=1` + warm-up, SSR starter flow). Full fresh evidence: 711 unit
  + integration tests, 242 demo smoke tests, 118 Playwright checks, all
  green (auditoría de cierre local, no publicada).
- Closure (executed audit 2026-09-25, all points closed): C100 62/62, I100
  90/90 (all E2E scenarios E2E_VERIFICADO, incl. 28 reactive cells and 6+3
  SSR cells). New E2E fixtures: `/e2e-probe-rx` Reactive Routes probes
  (Quarkus React/Svelte), `reactive-contracts.spec.ts` + JAX-RS rest-instant
  twin (Vue), SSR support in all 4 React/Svelte archetypes (+`hydrateRoot`),
  `E2E_SSR_PATH` in ssr-contracts. Fixes found by execution: reactive CSRF
  single-token adoption (dual-issuer 303s), protocol-exact SSR assembly (no
  nested `#app`), Spring `inertia.ssr.*` dotted keys do not bind (docs now
  canonical hyphenated). Quality gates blocking: PIT minion fixed (add-opens
  + aligned junit-platform-launcher; core 82%/70%), SpotBugs failOnError,
  per-module JaCoCo floors, SCA fail-closed (release tags + CI push job).
  Protocol decisions extracted to `inertia-core.protocol` (VersionPolicy,
  RedirectClassifier, PartialFilter, MergeLabels, ErrorWire; -447 lines in
  adapters, +36 core tests); documented divergences kept per adapter.
  Full evidence: 761 unit/integration + 242 demo smoke + 181 Playwright
  checks green on final code (4 intentional skips of the reactive-only CSRF
  test on the classic base; full evidence in the unpublished closing audit).

## 0.0.4

- Fase 0 (PLAN_MEJORA v4, H1–H5): versión única `0.0.4` con fuente central
  `version.properties` y `node scripts/check-versions.mjs` en CI; CSRF canónico
  `303 + flash` en visitas Inertia en Spring y Quarkus (fila 38 de la matriz
  corregida: `419` solo fuera de Inertia en Quarkus / pass-through en Spring);
  plantilla raíz v3 pura — `<div id="app">` sin `data-page`, page object solo en
  `<script type="application/json" data-page="app">` (ver nota de bytes abajo);
  `ROADMAP.md` regenerado desde el release actual; `docs/ssr-setup.md` sin
  ejemplo `laravel-vite-plugin`.
- Plantilla raíz v3: el payload JSON viaja una sola vez (antes dos veces:
  atributo `data-page` escapado + script). Medición del bootstrap
  (`<div id="app">` + `<script data-page="app">`, página de ejemplo de 299 B):
  antes 930 B → ahora 378 B, ahorro de 552 B (**59%**); el ahorro crece con el
  tamaño del page object porque se elimina la copia completa del atributo.
  Breaking change anunciado: el atributo `data-page` heredado (v1/v2) no se
  soporta ni como opción.
- Módulo reactivo Quarkus en estabilización: regresión de concurrencia G-17
  permanente en CI; README/docs lo marcan como estabilización en curso hasta un
  ciclo sin regresiones.
- Fase 1 (PLAN_MEJORA v4, H5): `specs/inertia-v3-compliance.yaml` como fuente
  única (59 requisitos PROTO-001–059 con status y test_ref) y
  `docs/protocol-compatibility.md` generado por
  `scripts/generate-compatibility-matrix.mjs` (gate en CI: regenera y falla
  ante cualquier diff; falla con IMPLEMENTED sin test_ref). Métrica:
  **Protocol 57/59 verified (5 con E2E Playwright)**. Filas nuevas: error bags,
  append/matchOn, infinite-scroll intent, once key/fresh/expiry, sharedProps,
  error estructurado SSR, bootstrap v3.
- Fase 2 (PLAN_MEJORA v4, H6–H13): TCK ejecutable ampliado a 39 casos
  (Spring/JAX-RS) y 21 (Reactive): once con key/expiry/combos, merge moderno +
  reset, infinite scroll con intent, error bags con nombre, uploads multipart
  (nuevo DSL `multipart` con CRLF), sharedProps; `BootstrapHtmlContractTest`
  en ambos adapters (8 fixtures §5); `SsrFailureClassifier` en core con
  logging en ambos handlers; fixes de paridad (supresión once eager en
  Quarkus, purge de vencidos en Spring, `always` vs `share` en partials).
  Matriz: **58/59 verified**.
- Fase 4 (PLAN_MEJORA v4, H14/H16/H18): `docs/NOT_SUPPORTED.md`; tabla
  Supported/Tested + matriz de versiones en README; sitio VitePress
  `docs-site/` (21 páginas) con deploy a Pages (`docs.yml`).
- Fase 5 (RC 0.0.4): perfil `apicheck` (japicmp 0.0.3→0.0.4: core MINOR,
  spring MINOR, quarkus MAJOR por `maxPageBytes` y ctor interno, ambos
  anunciados en `docs/migration.md`); RFC/deprecación en CONTRIBUTING;
  revisión externa en GOVERNANCE.
- Fase 3 (PLAN_MEJORA v4, H15/H20): release bloqueante con quality gates
  (`mvn clean verify -Pquality-gates`, PIT en modo informe — el minion de
  pitest 1.16.3 aborta en JDK 21, ver `release.yml` —, OWASP condicional a
  `NVD_API_KEY`); guards compartidos `RedirectTargets` (CRLF/schemes →
  400/400 sin emitir cabecera) y `PageSizeGuard` (`inertia.max-page-bytes`,
  32 MiB, → 413) con suites de seguridad en ambos adapters; frontera de
  confianza SSR documentada; `native-tests.yml` en tags `v*`; módulo JMH
  `benchmarks/` (531k/103k/171 ops/s en small/medium/large).

## 0.0.3

- Security, framework-first: `spring-inertia-security` and
  `quarkus-inertia-security` bridges (401 → 409 challenges, 403 Inertia
  pages, native CSRF ownership, fail-fast guardrails); hand-written
  `AuthFilter`s removed from every demo.
- Executable TCK (`inertia-tck`): normative YAML suite certified against
  Spring MVC, Quarkus JAX-RS and reactive routes.
- New `inertia-core` module: protocol model, pure SPIs, `VaryHeaders`,
  server head builder, sealed `InertiaResult`, testing and SSR resilience
  primitives shared by both adapters.
- Protocol parity: fluent `flash()` on renders/redirects, `clearHistory`
  config, XSRF `always|lazy` refresh policy, concurrent-isolation suites,
  CSP nonce SPI, precognition write guard, resilient SSR (breaker,
  supervisor, health) with MD5 response cache, enriched testing DSL
  (`where`/`has`/`missing`/`dumpDiff`), Micrometer metrics.
- New Maven archetypes: `inertia-spring-svelte-archetype` and
  `inertia-quarkus-svelte-archetype` (Svelte 5 starters).
- Release engineering: CycloneDX SBOM, SLSA provenance, signed artifacts
  via the Central Portal pipeline.

## 0.0.2

- GroupId and Java packages renamed `io.github.dg.*` → `io.github.diovamny.*`
  (namespace owned by the publisher; required by Maven Central).
- Quarkus upgraded 3.38.0 → 3.39.2 across modules, examples, archetypes and CI.
- New Maven archetypes published: `inertia-spring-vue-archetype`,
  `inertia-spring-react-archetype`, `inertia-quarkus-vue-archetype`,
  `inertia-quarkus-react-archetype` (Vue 3 / React 19 starters with native `Dockerfile`).
- Starter fixes backported where applicable: Quarkus statics served from
  `META-INF/resources`, Vite `outDir`/`app.*` entry, `emptyOutDir: false`;
  demo frontend builds bound to `generate-resources`.
- Adapter fixes: partial reloads keep explicit null props; Spring native
  `RuntimeHints` completed (`INTROSPECT` modernization, `ScrollProp`,
  `@ImportRuntimeHints`); deprecated APIs migrated (JSpecify, Jackson 3,
  Vert.x `authority()`, 422 naming).
- CI: contract E2E suite, archetype matrix, starter native builds with HTTP
  smoke, project Checkstyle gate at zero violations.

## Unreleased

### Nuevo: adaptador Spring Boot (`spring-inertia`)

- **`io.github.diovamny.spring.inertia:spring-inertia:0.0.1`**: adaptador Inertia.js v3
  para Spring Boot 4.1.x / Spring Framework 7 (síncrono, Spring MVC, AOT y
  GraalVM Native con `RuntimeHintsRegistrar`).
- API en paridad con el adaptador Quarkus: `Inertia` (render/redirect/back/
  location/flash/share/always/deferred/once/merge/optional/cached/rawJson,
  `MergeRule`), `InertiaResponse`, `InertiaRedirect` encadenado estilo Laravel
  (`with`, `withErrors`, `withInput`).
- Auto-configuration (`inertia.*`, 15 propiedades), SPI extensible
  (`FlashStore`, `JsonProvider`, `ErrorMapper`, `ComponentTransformer`,
  `UrlResolver`), validación con `@Valid` + Precognition (422 / flash de errors),
  CSRF con cookie `XSRF-TOKEN`, ETag lazy, SSR vía `SsrClient`, version mismatch
  409, merge props server-side en partial reloads, testing helpers
  (`InertiaPage`, `InertiaResultMatchers`).
- Paquete Quarkus renombrado a `io.github.diovamny.quarkus.inertia.*` (sin cambios
  funcionales).
- **Nuevo demo**: `examples/spring/spring-pingcrm` (Spring Boot 4.1 + Vue 3) —
  port completo de PingCRM (organizaciones, contactos, usuarios con foto,
  dashboard, reportes, autenticación por sesión PBKDF2, seed con datos fake,
  Flyway, soft deletes, imágenes con resize) sobre `spring-inertia`. 25 tests
  de integración MockMvc.
- **Nuevo demo**: `examples/spring/spring-kitchen-sink` (Spring Boot 4.1 +
  Vue 3) — port 1:1 del showcase Quarkus `examples/quarkus/kitchen-sink`
  (auth por sesión, Precognition, data loading: deferred/partial/scroll/
  polling/merge/once/optional props, formularios + file uploads, estado,
  HTTP API, layout/nav/redes, CRM con paginación) sobre `spring-inertia`.
  23 tests de integración MockMvc, H2 in-memory.
- **Demos reestructurados**: los demos Quarkus viven ahora en
  `examples/quarkus/` (demo-app, kitchen-sink, pingcrm, pingcrm-react) y los
  de Spring en `examples/spring/`; `examples/spring-demo` (básico) fue
  eliminado en favor de `spring-pingcrm`.
- **Fix boot del cliente v3**: `HtmlRenderer` ahora emite además el JSON de la
  página en un `<script type="application/json" data-page="app">` (placeholder
  `__INERTIA_PAGE_JSON__`), que es el formato que `@inertiajs/core` v3 lee al
  arrancar; sin él el cliente lanzaba `Cannot read properties of null
  (reading 'component')` y la pantalla quedaba en blanco. La plantilla raíz
  de spring-inertia y la del demo incluyen el nuevo script tag (el atributo
  `data-page` clásico se mantiene por compatibilidad).
- **Fix `errors` siempre presente**: el builder de página de spring-inertia
  ahora inyecta `props.errors` (mapa vacío si no hay errores) en cada render
  cuando `inertia.always-include-errors=true` (paridad con Laravel y con
  quarkus-inertia); antes la clave faltaba y componentes como
  `FlashMessages.vue` reventaban con `Cannot convert undefined or null to
  object` al hacer `Object.keys(props.errors)`. La clave sobrevive además a
  los partial reloads (como los always props).
- **Fix 404 silencioso**: las rutas y recursos estáticos inexistentes
  (`NoResourceFoundException`, p. ej. el probe de Chrome
  `/.well-known/appspecific/com.chrome.devtools.json`) ya no se convierten en
  un `UnhandledException` con stack trace: las visitas normales reciben un
  404 sin cuerpo y las visitas Inertia un page object JSON (application/json)
  con status 404 y el componente de error configurado; un `ErrorMapper`
  registrado sigue teniendo prioridad.

### Corregido: cookie `XSRF-TOKEN` descartada en contenedores reales

- `InertiaCsrfFilter` añadía la cookie `XSRF-TOKEN` **después** de ejecutar el
  chain de filtros; los contenedores reales (Tomcat) descartan cabeceras de una
  respuesta ya commiteada y el frontend nunca recibía el token. Ahora la cookie
  se añade **antes** de `filterChain.doFilter` (MockMvc no commitea respuestas,
  por eso el test previo no lo detectaba).
- Nuevo test de regresión `InertiaCsrfFilterTest` que verifica la cookie
  presente en el momento de ejecutarse el chain. Suite completa: 230 tests
  Quarkus + 75 Spring + 7 demo, todos verdes.

## 0.0.2 (2026-08-03)

### Páginas con status HTTP y páginas de error Inertia

- **`render(component, props, status)`** (y overloads `render(component, status)`,
  `render(enum, ...)`): permite renderizar una página con un código HTTP explícito
  (403/404/500, etc.) tanto en la respuesta JSON de requests Inertia como en el
  HTML de requests regulares (paridad con `Inertia::render(..., status)`).
- **Errores como página Inertia**: `InertiaExceptionMapper` y
  `ErrorResponseFactory` ahora producen una página Inertia
  (`{component, props: {status, message}, url, version}`) con el status real del
  error para requests Inertia — `WebApplicationException` (403/404) usa su
  status; excepciones sin manejar usan `inertia.error-status` (default `500`).
  Antes se devolvía un payload `530`/plano. Los requests no-Inertia mantienen el
  comportamiento previo (500 plano / passthrough).
- **Nueva config**: `inertia.error-status` (default `500`; para el comportamiento
  `530` anterior configurar `inertia.error-status=530`) e
  `inertia.error-component` (default `ErrorPage`).
- **`inertia.always-include-errors` cableada**: ahora controla si `errors` se
  incluye siempre (default `true`, comportamiento previo) o solo cuando hay
  errores. Antes estaba declarada pero no se leía.
- **`inertia.root-view` cableada**: usado como template por defecto del
  documento HTML cuando no hay override por request (default: `root-template`).
  Antes estaba declarada pero no se leía.
- **`ssr-bundle` eliminada**: propiedad declarada pero nunca consumida; se
  elimina de `InertiaConfig`.
- **Versión `sha256` content-based**: la estrategia `sha256` por defecto ahora
  hashea el contenido de `META-INF/resources` (cambia al reconstruir el
  frontend) en lugar de un timestamp de arranque. Sin webroot, mantiene el
  fallback anterior (hash por arranque).

### Redirect encadenado estilo Laravel

- **`InertiaRedirect`** (antes `BackRedirect`): todas las variantes de `back()`
  **y `redirect()`** devuelven ahora un `InertiaRedirect`, que implementa
  `Uni<Object>` por delegación (source-compatible con el código existente) y
  admite encadenado estilo Laravel:
  - `back().with("success", "Registro actualizado correctamente.")` /
    `redirect(url).with("success", ...)` — equivalente a
    `Redirect::back()->with(...)` / `Redirect::to(url)->with(...)`.
  - `.withErrors(Map.of("email", "invalid"))` — equivalente a
    `->withErrors([...])`.
  - `.withInput(Map.of(...))` — equivalente a `->withInput()`.
  - `flash(key, value)` / `flash(map)` como alias de `with(...)`.
  - El flash se escribe en el `FlashStore` en el momento del encadenado (mismo
    request que el redirect), así que `props.success` / `props.errors` llegan al
    frontend tras el 303.
- **Renombrado**: `BackRedirect` → `InertiaRedirect` (API nueva de este ciclo,
  sin usos externos; los tests y el demo se actualizaron).

## 0.0.2 (2026-08-03)

Refinamiento de paridad con los adaptadores oficiales (validado contra
`inertia-laravel` Middleware/ResponseFactory y `inertia-rails`
props_resolver/PropCacheable).

### Protocolo HTTP

- **303 selectivo**: la conversión `302 → 303` solo aplica a PUT/PATCH/DELETE y
  solo cuando el status previo es exactamente 302 (antes: cualquier no-GET con
  status 302/303). Extraído `normalizeRedirectStatus(method, status)` estático
  en `InertiaResponseFilter` (paridad con `Middleware.php:168-170`).
- **`errors` siempre presente**: el page object siempre incluye `errors`
  (paridad con el Middleware de inertia-laravel que hace
  `'errors' => Inertia::always(...)`); los errores flasheados se envuelven en
  `AlwaysProp` y sobreviven a partial reloads.
- **Headers custom por request**: `header(name, value)` / `headers(map)` en la
  interfaz `Inertia`, almacenados en context local Vert.x y aplicados por
  `InertiaResponseFilter` a toda respuesta (JSON, redirects y 409).
- **`back(status, headers)` y `back(status, headers, fallback)`**: firmas
  completas equivalentes a `ResponseFactory::back` de Laravel (referer →
  fallback → `/`); headers también en conflictos 409.

### Props

- **Dot-notation**: `PartialReloadProcessor` filtra con semántica de prefijo
  (`data.path` incluye `data.path.sub`, `except` con prefijo excluye
  subpropiedades) y `PageObjectBuilder` expande claves con `.` a mapas
  anidados (paridad `expand_dot_notation` de inertia-rails).
- **`shareInstanceProps(instance)`**: equivalente de
  `use_inertia_instance_props` — los getters del bean pasan a ser props cuando
  `render()` no recibe props manuales (igual que `view_assigns` de Rails).
- **Cached props con namespace**: las claves de `CachedPropStore` se prefijan
  con `inertia_rails/...` (paridad `PropCacheable#derive_cache_key`).

### Validación

- Flujo de validación (no precognition) verificado end-to-end:
  `ConstraintViolationException` en peticiones Inertia → `302` back + `errors`
  flash; precognition sigue devolviendo `422`.

### Testing helper

- Nuevas aserciones en `InertiaPage`: `assertUrl`, `assertVersion`,
  `assertProp(key, value)`, `assertNoDeferredProps`, `assertNoOnceProps`.

### Tests

- Adapter: **179** (unitarios + integración). Demo-app: **86** — total **265**,
  todos pasan.

## 0.0.1 (2026-08-02)

Primera release del adaptador `quarkus-inertia`, en paridad con el protocolo
Inertia.js v3 (validado contra `inertia-laravel` / `inertia-rails`).

### Protocolo v3

- `PageObject` completo: `deferredProps`, `mergeProps`, `prependProps`,
  `deepMergeProps`, `matchPropsOn`, `onceProps`, `scrollProps`, `sharedProps`,
  `rescuedProps`, `meta`, `encryptHistory`, `clearHistory`, `preserveFragment`.
- **Once props**: API `once(key, value[, customKey, expiresAt])` con
  `X-Inertia-Except-Once-Props` — el servidor omite resolver lo que el cliente
  ya tiene pero mantiene la metadata.
- **Merge props**: `merge(key, value[, deep])`, `prepend(key, value)` y
  `matchPropsOn` (`key.path`); las keys de `X-Inertia-Reset` se excluyen de la
  metadata de merge.
- **Deferred props**: `deferred(group, supplier)` — se resuelven solo en
  partial reloads; la metadata `deferredProps` se emite en la visita inicial.
- **Infinite scroll**: `scroll(key, metadata)` emite `scrollProps` con
  `previousPage/nextPage/currentPage/pageName` y respeta
  `X-Inertia-Infinite-Scroll-Merge-Intent` (append por defecto, `prepend` si el
  header lo indica).
- **Rescued props**: `rescue(key)` → `rescuedProps` (lista, formato v3).
- **Meta**: `meta(key, value)` / `meta(map)` — expuesto al root template como
  `pageMeta` y `pageTitle`.
- **Optional props**: `optional(key, resolver)` — nunca se resuelven en la
  carga inicial y solo se evalúan cuando un partial reload las pide
  explícitamente (`X-Inertia-Partial-Data`).
- **`back()` ergonómico**: `back(fallback)` y `back(status, fallback)`
  (equivalente al `back(status, headers, fallback)` de Laravel).
- **Inspección de shared data**: `getShared()` y `flushShared()`.
- **`getShared(key, default)`**: lectura puntual con fallback (equivalente a
  `Inertia::getShared($key, $default)`).
- **`merge(key, value, deep, matchOn...)`**: registra `matchPropsOn`
  (`key.campo`) junto con merge/deep-merge (equivalente a
  `Inertia::merge()->matchOn()`).
- **Versión runtime**: `version(version)` (override persistente sobre la
  estrategia configurada — `sha256`/`vite-manifest`/`custom`).
- **Root view por request**: `setRootView(name)` — prioridad sobre
  `inertia.root-template` para el render HTML.
- **SSR condicional**: `withoutSsr(paths)` / `disableSsr()` por request y
  `inertia.ssr-exclude-paths` global (matcher exacto o `*` wildcard).
- **Partial reloads**: `X-Inertia-Partial-Data/Except/Component`, `X-Inertia-Reset`,
  `X-Inertia-Error-Bag`.
- **Serialización limpia**: metadata vacía y flags `false`
  (`encryptHistory`, `clearHistory`, `preserveFragment`) se omiten del JSON.

### Precognition & prefetch

- Header-based (`Precognition`, `Precognition-Validate-Only`) en lugar de
  config flag; eliminada `inertia.precognition-enabled`.
- Éxito → `204` + `Precognition-Success: true`; errores → `422` con el page
  object; `Vary: Precognition`.
- Prefetch detectado via `Purpose: prefetch` / `X-Inertia-Prefetch`.

### CSRF

- Validación de `X-XSRF-TOKEN` contra la sesión Vert.x en mutaciones
  (no GET/HEAD/OPTIONS) → `419` en mismatch; comparación en tiempo constante.
- Cookie `XSRF-TOKEN` emitida por respuesta (`Path=/; SameSite=Lax`, sin
  `HttpOnly`, legible por el cliente Inertia).
- Property `inertia.csrf.enabled` (default `true`).

### Render & versiones

- `inertia.root-template` configurable (antes `index.html` hardcoded).
- Version mismatch → `409` + `X-Inertia-Location` + `X-Inertia-Version`; el
  flash data se conserva para el full reload posterior.

### Otros

- Eliminado `VersionMismatchHandler` (doble fuente de verdad, el
  `ResponseProcessor` ya lo manejaba).
- Tests: 79 en el adaptador (incluye CSRF, precognition, once props) y 83 en
  la demo-app (incluye infinite scroll, flash sobre 409, CSRF end-to-end).

### Paridad completa (features avanzadas)

- **Cached props**: `cache(key, resolver)` / `cache(key, ttl, resolver)`,
  `optional(key, resolver, cacheKey[, ttl])` y `deferred(group, name, resolver, cacheKey[, ttl])`
  respaldadas por `CachedPropStore` `@ApplicationScoped` con TTL opcional.
- **Flash API**: `getFlash(key, default)` / `pullFlash(key, default)` sobre el
  FlashStore SPI; allowlist con `inertia.flash-keys` (la descarga solo emite las
  keys configuradas) y `inertia.always-include-errors` para forzar `errors` siempre.
- **Component/URL hooks**: SPIs `ComponentTransformer` y `UrlResolver`
  (inyectables con `@Inject Instance<>`) y `render(Enum)` → `enum.name()`.
- **Full-page redirect**: `redirect(url, fullPage)` — en peticiones Inertia
  responde `409` + `X-Inertia-Location`; fuera de Inertia, 302 normal.
- **Error handling**: `handleErrorUsing(ErrorMapper)` por request y
  `ErrorResponseFactory` (`@ApplicationScoped`) — `530` + payload
  `{error: {message, exception}}`; `InertiaExceptionMapper` (`@Provider`)
  centraliza errores no controlados (500 en no-Inertia).
- **SSR de verdad**: `SsrHandler.render(page)` hace POST a `ssrUrl` + `/render`
  (con `RequestOptions.setAbsoluteURI`), `HtmlRenderer` usa el response en el
  root template (`{ssrBody}`/`{ssrHead}`) con fallback automático a CSR, y soporta
  exclusión por request/global con `withoutSsr`/`inertia.ssr-exclude-paths`.
- **ETag condicional**: `InertiaResponseFilter` computa un ETag SHA-256 de la
  representación y devuelve `304` en GET con `If-None-Match` (habilitable con
  `inertia.lazy-etag-enabled`, default `true`).
- **Testing helper**: `com.quarkus.inertia.testing.InertiaPage` — deserializa el
  page JSON y ofrece aserciones fluidas (`assertComponent`, `assertHasProps`
  parcial, `assertHasExactProps`, `assertNoProp`, `assertDeferredProps(…InGroup)`,
  `assertOnceProps`, `assertScrollProps`, `assertMeta`, familias merge/match).
- Tests finales: **150 en el adaptador** y **86 en la demo-app** (helper
  `InertiaPage` end-to-end incluido).
