# Release `0.0.8` evidence

> **Evidence for this repository only.** Not official approval, third-party
> certification, a full upstream parity audit, or a claim that upstream
> Laravel / Rails / `@inertiajs/*` maintainers accept this adapter. Verified
> scope is **Must-only (P0 + P1)** for `0.0.8`; `A-07`, `P2`, `A-09` /
> DevTools excluded. No unproven public-status or certification
> claims.

## Current state

- Branch `release-0.0.8`; baseline commit at evidence draft `845cceb3d06dc81943d2344e80addd92c5c8daac`.
- Prior committed phases on this branch:
  - `ed75a5e` Phase 0 SSoT/version guards/honest docs/release wiring
  - `5e565e5` Phase 1 redirects + method semantics + partial lists + flash/error
  - `13f1da2` Phase 2 P1-7 + P1-6 + A-02 + A-03 + A-04
  - `9f718fb` A-08a empty-200 flash restore
  - `130b7d7` P1-1/P1-2 lazy props
  - `85e205f` P1-3 metadata pruning
  - `a5a227f` P1-4 Referer/If-None-Match/Vary/filter order
  - `845cceb` P1-5 Precognition + `CamelizeProps`
- **P1-8** committed on this checkout: honest docs + evidence + upstream
  baseline + `initialDeferredProps`, `rescuedProps`, SSR setup, version=""
  tested notes, PIT conflict. Final verification re-run in this session;
  PIT numeric reconciliation remains a documented conflict.
- Branch `release-0.0.8` pushed to `origin`; no `v0.0.8` tag, no merge to
  `main`, no publishing, no official/certified status. The new CI run on the
  final evidence-fix SHA is the source of the release manifest.

## Verified in this session

| Phase | Change | Verification |
|---|---|---|
| **A-08a** | Empty-200 flash restore in Spring, Quarkus REST, Quarkus Reactive | full core + Spring + Quarkus + TCK regression; flash restore tests; drain→empty→restore→drain |
| **P1-1** | `OptionalProp`, lazy pruning, partial `only`/`except`, `except-once`, sharedProps, component matching | `P1LazyPropsSpringTest`; full regression |
| **P1-2** | Quarkus `Supplier`, root dot-paths, matching partials, reactive single-subscription/error/cancellation/order, shared keys, `renderVertx` contributors | `P1LazyPropsQuarkusTest`, `SharedPropsSeparationQuarkusTest`; full regression |
| **P1-3** | merge/prepend/deepMatch/scroll/once/deferred/liveProps pruning, `parentWasResolved`, `AlwaysProp`, reset, false-flag omission | `LivePropMetadataFilterTest`, `MergeLabels`, TCK, transports; `@inertiajs/core` `response.js` merge source check |
| **P1-4** | `SafeReferer`, `IfNoneMatch`, `Vary`, filter order, 304 GET/HEAD, 412 unsafe match, framework preconditions, ETag quoting | `SafeRefererTest`, `IfNoneMatchTest`, `InertiaFilterIfNoneMatchUnitTest`, `EtagQuarkusTest`, transports; full regression |
| **P1-5** | `InertiaReturnValueHandler` meta merge; Spring precognition; Quarkus propertyPath; unified `CamelizeProps` incl. `initialDeferredProps` | `CamelizePropsTest`; precognition tests; full regression |
| **P1-8** | docs honesty, SSR fix, Javadoc, evidence, baseline, readiness, version="" tested-not-promised, exclusions | `verify:metadata`, `verify:claims`, `docs:build`, `test:scripts`, full reactor; **PIT numeric conflict remains** |
| **Deps** | Root docs-tooling audit 6 -> 0 via `vite@6.4.6` + `katex@0.19.1` overrides | `npm install`, `npm audit`, `docs:build`, Playwright Mermaid smoke, 38/38 page crawl |
| **Evidence wiring** | `evidence:generate`, `verify:conformance-evidence`, `verify:e2e-matrix`, `verify:pit-floors`, `E2E-10` spec + 9 CI cells, always-uploaded Playwright artifacts, `Conformance evidence` job | local: floor check OK; checkers fail closed without `target/conformance-evidence.json`; real CI run pending |
| **Evidence fixes** | C100 per-transport `test_ref` closure via new reactive HTTP tests, SSR error-body proofs, `specs/java-test-transports.json` transport scopes; CI: unused-import fix, PIT skipped only on the Java 25 leg (class-file major 69), reactive Playwright probes for Quarkus React/Svelte, SSR `/ssr-rx` fixture for reactive cells, per-artifact (no `merge-multiple`) downloads | checkstyle 0 violations on the three modules with `includeTestSourceDirectory=true`; `verify:metadata`, `verify:e2e-matrix`, structural E2E (99 cells/0 gaps), matrix regeneration (79 rows, 334 refs), synthetic manifest C100 79/79 + E2E 11/11; `ReactiveRouteInertiaTest` 17/17 and the modified Spring/Quarkus suites pass locally |

## Commands used (local Windows + CI-shaped equivalents)

PowerShell on Windows:

```powershell
.\mvnw.cmd -B -pl inertia-core,spring-inertia,quarkus-inertia -am test
.\mvnw.cmd -B -pl inertia-core test "-Dtest=CamelizePropsTest"
.\mvnw.cmd -B -pl quarkus-inertia -am test "-Dtest=EtagQuarkusTest" "-DfailIfNoTests=false" "-Dsurefire.failIfNoSpecifiedTests=false"
npm run test:scripts
npm run verify:metadata
npm run verify:claims
npm run docs:build
```

Linux CI equivalent for release:

```bash
./mvnw clean verify -Pquality-gates -DskipStaticAnalysis=false -DskipMutationAnalysis=false -DskipDependencyCheck=true
# Java 25 compatibility leg: same command with -DskipMutationAnalysis=true
# (PIT 1.17.4 cannot read class-file major version 69). Tests, JaCoCo and
# Checkstyle still run on 25; no PIT floor is lowered.
npm run test:scripts
npm run verify:metadata
npm run verify:claims
npm run docs:build
```

## Module test results in session

- `inertia-core`, `spring-inertia`, `quarkus-inertia`, `inertia-tck` `-am`:
  **full reactor BUILD SUCCESS** after P1-1 through P1-5 verified pushes on
  this branch's checkpoint; **P1-8 re-run pending in this checkout**.
- `@inertiajs/core@3.11.0` **source check** of `dist/response.js`:
  `pageResponse.liveProps = {...(page.get().liveProps || {}), ...(pageResponse.liveProps || {})}`;
  omitted keys preserved; re-emitted key replaces per key. Temp-only package
  install; repo dependencies untouched. Dynamic render probe could not call
  internal `page`, but source path was verified. 
- `@inertiajs/* 3.11.0`, Laravel `3.8.0`, Rails `3.24.0` baseline pins read;
  no full feature parity inference. 

## Dependency audit (docs tooling)

Root `npm audit` went from 6 findings (2 low, 3 moderate, 1 high) to 0 through
two transitive `package.json` overrides: `vite@6.4.6` (VitePress 1.6.4 now
uses a patched Vite/esbuild chain) and `katex@0.19.1` (the only Mermaid
diagram is a sequence diagram without KaTeX math). Verification: `npm install`,
`npm audit` (0), `npm run docs:build`, a Playwright smoke check (Mermaid SVG
rendered, no console/page errors) and a crawl of all 38 generated HTML pages
(HTTP 200, no console errors). Details:
[`npm-audit-remediation-2026-12-10.md`](npm-audit-remediation-2026-12-10.md).
This is a docs-tooling fix, not a runtime-adapter security claim; re-run it on
the tagged SHA.

## Evidence pipeline wiring (local checks only; CI run pending)

Release evidence is now generated from artifacts instead of hand-edited
`verified_cells`:

```bash
node scripts/check-pit-floors.mjs
node scripts/generate-conformance-evidence.mjs \
  --junit-dir artifacts/java --e2e-dir artifacts/e2e \
  --sha <sha> --run-id <run> --run-attempt <attempt> \
  --output target/conformance-evidence.json
npm run verify:conformance-evidence
npm run verify:e2e-matrix
```

`verify:conformance-evidence` and `verify:e2e-matrix` fail closed without a
manifest, on SHA mismatch and on any `failed`, `skipped`, `not-run` or missing
required cell. The manifest uploads as the `conformance-evidence` artifact.
`docs/protocol-compatibility.md` still regenerates from the versioned specs and
is not evidence of a browser run.

Per-transport C100 evidence is explicit in
`specs/java-test-transports.json`. Quarkus test classes that exercise code
shared by the JAX-RS and Reactive Routes transports are listed with the
transports they serve; the generator fails closed on missing, malformed or
duplicate entries. Transport-specific cells (`ETag`/304, history flags,
`X-Socket-Id`) have dedicated reactive HTTP tests in
`ReactiveRouteInertiaTest`; SSR fallback and precognition responses are covered
by the shared response/SSR unit tests. A scoped class still needs a real passing
JUnit report, so the map changes attribution, never pass/fail status.

## Requirements status

| Requirement | Status |
|---|---|
| P0 + P1 Must-only `0.0.8` | **P1-1..P1-8 + A-08a etc. implemented pieces; P1-8 final verification pending** |
| `A-07` | **Excluded**; not implemented; honestly documented; complete deferral to `0.0.9` only if not included with required tests per plan |
| `P2` | **Excluded**; `forgetFlashed`, `InertiaPage.fromHtml`, `$bigint` testing DSL, `withSharedData`, `version=""` *new semantic*, toolchain upgrades documented |
| DevTools (`A-09` / ADR 007) | **Excluded**; no implementation/claims |
| `live_props_broker_e2e_claim` | **`false`**; no real broker E2E claim; application-owned broker/publisher |
| Official readiness | **Internal assessment only**; no official approval/certification; [`OFFICIAL_READINESS.md`](OFFICIAL_READINESS.md) |

## Known open conflicts

1. **PIT numeric floors.** Requirement P1-8 lists per-module `core 60/75`,
   `adapters 45/65`, `spring-security 35/60`, `quarkus-security 10/10`,
   `TCK 25/25`. Currently verified POM + workflow uses
   `pit.mutation.minimum=5`, `pit.coverage.minimum=20`; existing
   `NOT_SUPPORTED.md` wording references `45/65`. No threshold was lowered;
   no PIT per-module report was fabricated. CI PIT must run on Linux with real
   reports. 
2. **`docs:build` generated artifacts** must be regenerated; no claim of
   "no pending diff" until checked. 
3. **`version=""`.** Currently tested `X-Inertia-Version` blank/absent +
   `VersionPolicy` empty-string behavior; no new `version=""` semantic. 
