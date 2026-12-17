# Release summary (0.0.8)

Generated from the validated conformance manifest on 2026-12-17. Do not edit by hand:
run `npm run docs:summary` (or `node scripts/generate-release-summary.mjs`) after
regenerating the manifest with `npm run verify:compliance`.

## Compared versions

| Reference | Version |
| --- | --- |
| Inertia protocol | v3 |
| Official clients | pinned 3.11.0 (validated by `npm run verify:clients`) |
| Adapter packages | 0.0.8 on the `release-0.0.8` branch |

## Automated conformance (server contracts)

- **C100:** 78/78 contract obligations verified on all three transports.
- These are this project's own automated checks against the documented protocol,
  not a certification issued by the Inertia.js core team.

## Browser interop

- **I100:** 11/12 scenarios, 99/108 transport cells observed with the official clients.
- Interop is only credited when a real client was observed, so a server-side
  ✅ never counts as interop.

## Exclusions

- DevTools Server Protocol is out of scope by design (see
  `docs/NOT_SUPPORTED.md`).
- Optional integrations (SSR sidecar, live-prop broker, native image) are
  gated separately and need their own environments; see
  `docs/ssr-runtime-evidence.md` for exactly what is proven locally versus in CI.
- Simulated evidence is never presented as real delivery: the live-prop
  `BroadcastChannel` test is labelled as a simulation on purpose.

## Pending items and their evidence

Open cases remain listed with their reason in
`docs/protocol-compatibility.md`. A case without evidence stays pending: it is
never marked verified from a filename alone.

## Native image and measurements

Latency/memory measurements under identical load are attached as CI artifacts by
`.github/workflows/native-tests.yml` (`scripts/probe-native-metrics.mjs`).
The record carries the probe parameters, the SHA-independent environment and the
binary size, so a regression is traceable. No improvement is claimed without the
"before" record from the previous commit.

## Traceability

- Source of truth: `specs/inertia-v3-compliance.yaml`, `specs/e2e-compliance.yaml`.
- Per-finding contracts (H01–H10, A01–A04): `specs/h-findings-contracts.yaml`,
  referenced from the manifest notes with module + class + method.
- Migration and rollback: `docs/migration.md`, `docs/rollback-drill.md`.

## API changes in 0.0.8

See `CHANGELOG.md`. Highlights that affect consumers:

- Flash is no longer mirrored flat into `props` by default (`page.flash` is the
  single source; opt-in `inertia.flash-mirror-props` remains for older apps).
- `errors` is emitted as `{}` whenever error reporting is enabled, even after a
  partial reload of another prop.
- Prop failures propagate to the framework error handler unless the prop is
  declared rescued; a rescued failure is omitted from the payload and reported
  once in the server log.
- Once props are read from `X-Inertia-Except-Once-Props` **before** the provider
  runs, so an already-seen value costs zero provider invocations.
- The SSR cache key includes the identity context (session, locale, version,
  flash), so two sessions never share a server-rendered fragment.
