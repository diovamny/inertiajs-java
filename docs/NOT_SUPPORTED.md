# What is NOT supported (yet) and why

Honest scope for `0.0.8` (branch `release-0.0.8`). Each item links its tracking row in
[`specs/inertia-v3-compliance.yaml`](../specs/inertia-v3-compliance.yaml)
or its release task. Policy: [`COMPATIBILITY_POLICY.md`](COMPATIBILITY_POLICY.md).
v3 clients only; no legacy v1/v2 mode, no `2.x` support row.

## Protocol surface (status verificado en `specs/inertia-v3-compliance.yaml`)

- **Explicit `append()` API** (`PROTO-054B`, `TESTED`): `MergePlan` +
  `mergeable().append().prepend().matchOn()` con TCK en 3 transportes y
  verificado en todas las celdas E2E (`E2E-05`). No se soportan sintaxis no
  normativas ni mutaciones directas sin `MergePlan`.
- **Multiple messages per field** (`PROTO-053B`, `TESTED`): `ValidationErrors`
  + `inertia.validation.all-errors` (default `false` = compatibilidad
  `Map<field, message>`; `true` = arrays ordenados) en flash, bags y
  Precognition, con el mismo JSON en los 3 transportes y verificado en todas las
  celdas E2E (`E2E-04`).
- **Instant-visits `sharedProps` client behavior** (`PROTO-057B`,
  `E2E_VERIFICADO`): el campo se serializa (`PROTO-057A`) y el comportamiento del
  cliente oficial se encuentra verificado en las 9 celdas E2E (`E2E-06`).
- **`browserApi` / `sourceLocation` in SSR failures**: local failures
  classify as `unreachable / timeout / error-status / unknown` with hints
  (server-side only); sidecar-reported browser details travel inside render
  payloads, not in the classification.
- **Legacy v1/v2 root template** (`<div data-page>`): intentionally
  unsupported, not even opt-in (v3-pure, −59% bootstrap bytes). It is rejected
  at render time with `InertiaLegacyTemplateException`. Migration path:
  [client upgrade guide](migration-from-inertia-v1-v2.md). No legacy API.
- **Automatic 419 for non-Inertia CSRF failures**: removed from the default
  posture. All transports pass non-Inertia writes through to native framework
  security; `inertia.security.non-inertia-csrf-action=reject-419` restores the
  old reactive behavior explicitly.

## Transports and platforms (Reactive Routes is stable)

- **Quarkus Reactive Routes**: stable target, same contract as Spring MVC and
  Quarkus REST. Graduation completed with the Fase F fixes (no event-loop
  blocking, no split package) plus full I100. Evidence: TCK on 3 transports +
  `reactive-stress` green, and verified in all 9 E2E cells. Any remaining
  divergence is a `NO_APLICA` row with justification or an open P0/P1 bug — see
  [reactive parity](reactive-parity.md).
- **Inertia DevTools Server Protocol**: intentionally out of scope. The
  Inertia DevTools browser extension defines server endpoints and internal
  hook introspection (`/__inertia_devtools`, request-correlation headers,
  real-time prop inspection panels) implemented specifically in the Laravel
  and Rails adapters. The Java adapter prioritizes security, performance and
  a minimal attack surface in corporate environments, omitting internal
  telemetry endpoints from the production runtime. The extension's basic
  functionality (network-level page-object inspection) works against any
  correct v3 server without additional endpoints. **Decision documented in
  [ADR 007](adr/007-devtools-exclusion.md).** (`A-09`.)
- **WebFlux / Spring reactive web**: not supported. Supported Spring target
  is Spring MVC; reactive targets are Quarkus REST + Quarkus Reactive Routes.
- **Frontend behavior** (polling, prefetching, UI state): client-side, proven
  by E2E contracts, not implemented server-side.

## Live Props limits (no broker parity claim)

- Live Props in `0.0.8` cover render-time prop registration, metadata
  (`listeners`, `channel.type`, `channel.name`, `channel.params`, `events`,
  `throttle`), `deferred + live`, partial filtering + `parentWasResolved` +
  `AlwaysProp`, reject `live + {merge, prepend, deepMerge, matchOn,
  applyMergePlan, scroll}` in both call orders, and client merge preserving
  omitted keys. 
- Live channel updates still require an **application-owned broker + publisher**
  (Pusher/Soketi/Reverb/custom compatible broker, etc.). `inertia-core` ships
  the typed contract for that job — `LivePropEvent` (channel, event,
  JSON-compatible payload, `exceptSocketId`), `LivePropPublisher`,
  `LivePropSubscriber` and `LivePropAuthorizer` — plus a dependency-free
  reference publisher (`LocalLivePropPublisher`, in-JVM multicast with
  channel filtering, per-connection authorization, `X-Socket-Id` exclusion
  and unsubscribe-on-unmount), but it still ships **no WebSocket server** and
  requires no Redis/Pusher/Kafka. `A-07`, real-broker E2E claim remains off:
  `docs/release-gates.yml` keeps `live_props_broker_e2e_claim: false` and the
  browser proof stays a clearly labelled `BroadcastChannel` simulation
  (`e2e/live-props-broker.spec.ts`). Channel
  authentication/authorization, tenant isolation, secrets, `toOthers`,
  `socketId`, payload design remain application responsibility. A pushed
  event without `props` triggers reload under application authorization; it is
  not a full prop reset. No claim of Laravel `Broadcast` or Rails Action Cable
  equivalent.

## Operations

- **Configurable JPA guardrails**: serializing full JPA entities as props is
  discouraged (lazy-loading cascades, private-field leaks) — use
  DTOs/records/projections. Automatic entity filtering is intentionally rejected
  to prevent silent failures. Instead, `inertia.guardrails.jpa.mode=warn|error|disabled`
  provides diagnostics and fail-fast detection, with OSIV warnings at startup.
  See [Props Security](props-security-guide.md).
- **Remote SSR sidecars**: supported only with explicit validation
  (`SsrEndpointPolicy`, fail-fast at startup); default posture is
  `localhost` (see `ssr-setup.md#trust-boundary`).
- **PIT mutation gate**: full-reactor mutation analysis is a CI gate, not a
  local one — it exceeds a local workstation's practical runtime. Module floors
  for `0.0.8` are `inertia-core 60/75`, adapters `45/65`,
  `spring-inertia-security 35/60`, `quarkus-inertia-security 10/10` and
  `inertia-tck 25/25`; they are declared in the module POMs and validated by
  `npm run verify:pit-floors`. The root `5/20` values guard future modules and
  are not release module floors. `@QuarkusTest` classes stay excluded for
  runtime/CI cost, not technical impossibility. Real per-module Linux PIT
  reports are still required for release; the earlier `45/65` wording is
  historical adapter evidence, not the current plan floor.
