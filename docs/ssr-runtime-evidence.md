# SSR, native and runtime evidence (A03)

This document records what is **proven**, what is **wired** and what remains
**unproven locally** for the SSR / reactive-routes / native-image work of the
`release-0.0.8` plan. It exists so that no measurement is presented as a result
it is not.

## A03.1 · Template and hydration

**Proven in code**
- The v3 bootstrap carries the page object exactly once (`data-page` script tag).
  `HtmlRenderer` (both adapters) replaces the root region on SSR success with the
  sidecar body, keeping a single `#app` element marked `data-server-rendered`
  and a single `<title>` slot, so every official client hydrates instead of
  re-mounting.
- `e2e/ssr-hydration.spec.ts` asserts exactly this: one root, one
  `script[data-page]`, one `<title>`, no hydration/duplication errors on the
  console. It is parametrized with `E2E_SSR_FRAMEWORK` (vue / react / svelte).
- The native smoke steps of `.github/workflows/native-tests.yml` assert the SSR
  header slot is populated.

**Wired in CI, not yet run here**
- The spec runs in the `ssr-e2e` job of `.github/workflows/ci.yml`, next to
  `ssr-contracts.spec.ts`, for every framework (`E2E_SSR_FRAMEWORK` comes from
  the matrix) and for both the default and the `/ssr-rx` reactive route. The
  CSR-fallback step runs its A03.2 case with the sidecar down. It is not part of
  the generic Playwright matrix because it needs a booted demo plus the sidecar.
- Until it has been executed on CI, its result is **not_run**, not **passed**.

## A03.2 · Failure and recovery parity

**Proven**
- Quarkus `SsrHandler` now calls `breaker().recordFailure()` on every failure.
  Before this change the breaker was never opened, so with the sidecar down
  Quarkus kept paying `connect + read` on every request while Spring failed fast.
- A non-2xx sidecar response is carried in `SsrFailureClassifier.SsrStatusException`,
  so both adapters classify it as `error-status` instead of `unknown`.
- `SsrHandlerBreakerTest` (Quarkus) proves the breaker opens after two
  consecutive failures, fails fast without touching the sidecar, and closes
  again after a successful call.
- `SsrClientSidecarTest.errorStatusBodyIsNeverSurfaced` (Spring) proves a failed
  status falls back to client-side rendering and never surfaces the sidecar body.

**Unproven locally**
- The full "sidecar down → user keeps a usable page → sidecar recovers" browser
  cycle is executed by `e2e/ssr-hydration.spec.ts` and the existing
  `ssr-contracts.spec.ts` `fallback` case; both need a running demo.

## A03.3 · Cache identity

**Proven**
- `SsrResponseCache.key(pageJson, identityContext)` is the MD5 of the page JSON
  plus an identity dimension, so two sessions, users or locales never share a
  personalized SSR fragment. The asset `version` and the `flash` payload are part
  of the page JSON, so a new deploy or a new flash message changes the key.
- `SsrResponseCacheIdentityTest` (core) covers key separation, public entries
  sharing one slot, version/flash separation, and 200 alternating concurrent
  reads across 4 sessions with zero mixing.
- Spring: `SsrCachePolicy.identityContext()` derives a **hashed** session id plus
  the locale; `SsrCachePolicy.NO_CACHE` skips caching entirely.
  `SsrCacheIdentitySpringTest` proves two sessions do not share a fragment
  (sidecar called exactly twice for two sessions), locale changes the key,
  `NO_CACHE` is never stored nor read, and the raw session id never appears in
  the derived identity.
- Quarkus: `SsrCachePolicy` gained the same derivation from the Vert.x request,
  and `HtmlRenderer` now keys the cache by `(page JSON, identity)`.
  `HtmlRendererUnitTest` proves the sentinel bypasses the cache and that the
  identity participates in the key.

**Regression found and fixed during this plan.** Both adapters previously cached
by page JSON only, so two different users would have received each other's
server-rendered HTML. The identity dimension was already written in
`SsrCachePolicy` but never read by `HtmlRenderer`. See the two test classes
above for the regression guard.

## A03.4 · Native image, latency and memory

**Proven**
- `.github/workflows/native-tests.yml` builds **real** native binaries from the
  generated starters (Quarkus via the Mandrel jdk-25 container builder, Spring
  via a locally installed Mandrel 25) and boots them, then asserts HTML +
  Inertia JSON over HTTP. A library-only compile proves nothing, so the
  generators are run for real.
- `scripts/probe-native-metrics.mjs` (new) performs an **identical-load** probe:
  one fixed path, fixed method, fixed request count and concurrency, a warm-up
  phase excluded from the stats, and p50/p95/p99 + peak RSS + binary size in a
  JSON record. The workflow uploads that record as a CI artifact next to the logs.
- `scripts/lib/native-metrics.test.mjs` (new, 6 cases) proves the probe fails
  closed: no `--url`, no positive `--requests`, an unreachable warm-up, and any
  non-2xx response under load all produce a non-zero exit instead of a green
  record. It also proves the percentiles stay ordered.

**Not proven locally, and why.** A GraalVM/Mandrel toolchain is not installed on
the machine that produced this plan, so no native binary, no RSS measurement and
no latency/memory comparison was executed here. The numbers are produced by the
`Native Image Tests` workflow and attached as artifacts
(`quarkus-native-evidence`, `spring-native-evidence`).

**Rule for the comparison.** "antes" and "después" records must come from the
same runner, same probe flags and same payload. The record carries
`probe.requests`, `probe.concurrency`, `probe.client`, `started_at` and
`binary_size_bytes` so a diff is traceable. A change in p99 or peak RSS is
**investigated**, never presented as an improvement: native-image performance
depends on the host's CPU, memory pressure and whether a previous build is warm
in the cache.

## A03 · Reactive Routes

**Proven**
- `ReactiveStressTest` (Quarkus) is the concurrency guard: it proves
  `InertiaContextLocals` never lets two concurrent reactive visits cross-read
  headers, which is what would corrupt `X-Inertia-Except-Once-Props`,
  partial-component and version isolation.
- `P1LazyPropsQuarkusTest.failurePropagation` and `.cancellationPropagates`
  prove the reactive contract of H07 on suppliers: a failure propagates and a
  cancellation propagates without producing a value or a rescue record.

## Summary table

| Check | Status | Where |
|---|---|---|
| One root / one `data-page` / one `<title>` | proven in code; spec wired in CI, not run here | `HtmlRenderer`, `e2e/ssr-hydration.spec.ts`, `ssr-e2e` job |
| Sidecar failure classification | proven | `SsrFailureClassifier`, `SsrHandler`, `SsrClient` |
| Breaker opens on Quarkus failure | proven | `SsrHandlerBreakerTest` |
| SSR cache identity (session / locale / version / flash) | proven + regression fixed | `SsrResponseCacheIdentityTest`, `SsrCacheIdentitySpringTest`, `HtmlRendererUnitTest` |
| `NO_CACHE` bypass | proven | `SsrCacheIdentitySpringTest`, `HtmlRendererUnitTest` |
| Native build + HTTP smoke | wired in CI, not run here | `.github/workflows/native-tests.yml` |
| Latency / memory under identical load | harness proven, numbers pending CI | `scripts/probe-native-metrics.mjs`, `scripts/lib/native-metrics.test.mjs` |
| Reactive cancellation / no event-loop blocking | proven | `ReactiveStressTest`, `P1LazyPropsQuarkusTest` |
