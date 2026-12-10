# Official readiness evaluation — Inertia.js Java Adapters `0.0.8`

> **Internal readiness assessment, not official approval.**
> This document does **not** constitute official approval, certification, a
> compatibility certificate, a security audit, an SLA, or third-party
> verification. No unproven public-status or certification claims are made. The release can only say what this
> repository's own tests, docs and evidence show; upstream maintainers decide
> any official adapter status.

## Scope

- Branch `release-0.0.8`; intended tag `v0.0.8` (not created here until all
  gates are green on the tagged SHA).
- Pass scope: **Must only** (P0 + P1 `0.0.8`). Optional `A-07`, `P2`, `A-09` /
  Inertia DevTools Server Protocol are excluded and documented.
- Target is **official-adapter readiness**, not claiming official status.
- Baseline pins: Laravel `3.8.0`, Rails `3.24.0`, `@inertiajs/* 3.11.0`;
  see [`upstream-adapter-baseline-2026-12-06.md`](upstream-adapter-baseline-2026-12-06.md).
- `live_props_broker_e2e_claim: false` in [`docs/release-gates.yml`](release-gates.yml);
  no real-broker Live Props E2E parity claim; publisher/broker/auth is
  application responsibility.

## What can honestly be said

| Area | Status | Evidence boundary |
|---|---|---|
| Core protocol correctness | Verified subset | `inertia-core`, TCK and adapter suites in [`release-0.0.8-evidence.md`](release-0.0.8-evidence.md); not full upstream parity |
| Spring MVC | Verified subset | `spring-inertia` tests; same prop/camelize/precognition contracts as other transports |
| Quarkus REST | Verified subset | `quarkus-inertia` JAX-RS transport tests |
| Quarkus Reactive | Verified subset | `quarkus-inertia` reactive tests; `ReactiveStressTest`; no event-loop blocking |
| Flash / redirects / partial reload | Verified subset | flash restore, redirect classification, `PartialFilter`, `PartialReloadProcessor`, TCK |
| `camelizeProps` | Verified subset | shared `CamelizeProps`, identical across transports; collision rejection |
| `deferred`, `merge`, `prepend`, `deepMerge`, `matchOn`, `scroll`, `once`, `live` | Partial / verified subset | repo tests; upstream parity not claimed for every nuance; check baseline per feature |
| Live Props | Partial | listener metadata `type+name`, `params`, emitted `__inertia`, `@inertiajs/core` client merge; no A-07 broker API; no E2E claim |
| SSR | Partial | sidecar `unreachable/timeout/error-status/unknown`, fallback; no `browserApi/sourceLocation` in local classification; external sidecar required |
| Security | Separate verification | `spring-inertia-security`, `quarkus-inertia-security`; not this page's claim |
| Big integers | Partial | preserved `$bigint` where implemented; BigInt Reactive parity still pending unless separately verified |
| Dependency audit (docs tooling) | Remediated locally | root `npm audit` is 0 after `vite@6.4.6` and `katex@0.19.1` overrides; see [`npm-audit-remediation-2026-12-10.md`](npm-audit-remediation-2026-12-10.md); re-run on tagged SHA |

## Explicitly excluded / unsupported

- **Inertia DevTools Server Protocol** (`A-09` / ADR 007): no implementation,
  no claims; see [`docs/adr/007-devtools-exclusion.md`](adr/007-devtools-exclusion.md).
- **WebFlux**: not supported; only Spring MVC + Quarkus REST + Quarkus Reactive.
- **A-07**: typed `InertiaBroadcastEvent`, `Live.on`, `LiveEnvelope` /
  `BroadcastProps`, real-broker E2E are not implemented in `0.0.8`; deferred
  unless separately implemented + verified; complete deferral to `0.0.9`
  otherwise.
- **P2**: `forgetFlashed`, `InertiaPage.fromHtml`, `$bigint` testing DSL,
  `withSharedData`, `version=""` new semantics, toolchain-only improvements;
  only `version=""` currently tested behavior is documented, no new promise.
- Live Props broker ownership excluded: no built-in WebSocket server, no
  required Pusher/Soketi/Reverb/Redis/Kafka, no Laravel `Broadcast` /
  Rails Action Cable equivalent, no broker auth inside Java adapter.

## Known open release blockers / conflicts

1. **PIT numeric floors need reconciliation.** P1-8 names per-module targets:
   `core 60/75`, `adapters 45/65`, `spring-security 35/60`,
   `quarkus-security 10/10`, `TCK 25/25`. The repository's currently verified
   root POM + release workflow PIT settings are `pit.mutation.minimum=5`,
   `pit.coverage.minimum=20`; existing verified wording in `NOT_SUPPORTED.md`
   says `45/65`. This conflict cannot be closed by docs-only edits; thresholds
   must not be lowered, and per-module PIT evidence from real reports is
   required. `docs:build`, unit, protocol, E2E, security and other quality
   gates must still run; none may be disabled to satisfy this note.
2. **Tag/publish** not performed; no push; no official approval.

## Readiness checklist

- [ ] Full `mvnw clean verify -Pquality-gates` on Linux CI for tagged SHA
- [ ] Full `npm run test:scripts`, `npm run verify:metadata`, `npm run verify:claims`
- [ ] `npm run docs:build`; generated `llms-full.txt` up to date; no pending diff
- [ ] C100 / I100 from real reports on tagged SHA; no `NOT_RUN`→`N/A`
- [ ] E2E matrix for required transports/clients, if release gates require
- [ ] PIT floors reconciled with real per-module reports, no threshold lowering
- [ ] `npm audit` on tagged SHA stays at 0; local tree is 0 after the
      `vite@6.4.6` / `katex@0.19.1` overrides, documented in
      [`npm-audit-remediation-2026-12-10.md`](npm-audit-remediation-2026-12-10.md)
- [ ] Release notes honest; excluded tracks not presented as implemented
- [ ] Official readiness requested separately from upstream, if ever needed
