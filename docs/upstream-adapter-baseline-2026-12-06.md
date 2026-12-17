# Upstream adapter baseline — 2026-12-06

> **Evidence baseline, not a certification.** Feature status means what this
> repository can show with code/tests/docs. It does not infer parity from class
> names, version numbers, or upstream feature lists. No official approval,
> third-party certification, or unproven public-status claims. `Implementado` = implemented in this adapter with
> repo evidence for the described subset; `Parcial` = partial/scope-limited;
> `Excluido` = explicitly out of scope; `No evaluado` = not checked in this
> release, no conclusion.

## Pinned upstream baselines

All pins verified read-only on 2026-12-09 against the published remote tags /
package registry; original baseline date in filename preserved per plan.

| Upstream | Pinned version / tag | Commit / digest | Source |
|---|---|---|---|
| Laravel `inertiajs/inertia-laravel` | `3.8.0` tag `v3.8.0` | `ee6aa7a7cb0dc384573abec561a96fea4dc64af9` | `git ls-remote ... refs/tags/v3.8.0` |
| Rails `inertiajs/inertia-rails` | `3.24.0` tag `v3.24.0` | `5102d8dba738493c51575162666288e6b38057aa` | `git ls-remote ... refs/tags/v3.24.0` |
| Inertia.js monorepo `inertiajs/inertia` | `@inertiajs/* 3.11.0`, tag `v3.11.0` | `5ad134fcc85bd9d110c0013b4598d49f5366dc56` | `git ls-remote ... refs/tags/v3.11.0`; `npm view @inertiajs/core@3.11.0 version` |
| `@inertiajs/core` npm | `3.11.0` | repo tag commit above; package digest not separately recorded | `npm view`, source check of `dist/response.js` |
| `@inertiajs/react` npm | `3.11.0` | same monorepo tag `v3.11.0` | `npm view`, repo pins `3.11.0` checked by `check-client-versions` |
| `@inertiajs/vue3` npm | `3.11.0` | same monorepo tag `v3.11.0` | `npm view`, repo pins `3.11.0` checked by `check-client-versions` |
| `@inertiajs/svelte` npm | `3.11.0` | same monorepo tag `v3.11.0` | `npm view`, repo pins `3.11.0` checked by `check-client-versions` |

Repo client pinning check (`npm run verify:metadata`, client version check)
validates `@inertiajs/*` sources at **`3.11.0`** when run. The checker output
for this repo reports `Client version check OK`. If not rerun on a checkout,
treat this cell as **No evaluado** for that checkout.

## Feature classification

### Rendering, props, partial reload, `camelizeProps`

| Feature | Status | Evidence / limits |
|---|---|---|
| Basic component render + shared props + errors + flash | `Implementado` (subset) | `Inertia`, `PageObjectBuilder`, `SharedDataRegistry`, tests; no full upstream parity |
| Lazy `Supplier`, `ProvidesInertiaProperties`, `OptionalProp`, `OnceProp`, `Deferred`, `AlwaysProp`, `merge`, `prepend`, `deepMerge`, `matchOn`, `scroll`, `rescued`, `live`, `cached`, `sharedOnce` | `Parcial` | many transports + tests; not every upstream nuance; A-07 excluded |
| `Optional` omit + `OptionalProp` + supplier pruning | `Implementado` (subset) | P1-1; `OptionalPropsIntegrationTest`, `P1LazyPropsSpringTest` |
| Quarkus `Supplier` + reactive single-subscription/error/cancel/order + `sharedProps` + `renderVertx` contributors | `Implementado` (subset) | P1-2; `P1LazyPropsQuarkusTest`, `SharedPropsSeparationQuarkusTest`, `ReactiveStressTest` |
| `except-once`, matching partial `only`/`except`, component match, root dot-path `auth.user`, numeric indices | `Implementado` (subset) | `PartialFilter`, `LivePropSelection`, `PropPaths`, `P1LazyProps*`, TCK; not `A-07` |
| Metadata pruning `deferredProps`, `mergeProps`, `prependProps`, `deepMergeProps`, `matchPropsOn`, `onceProps`, `scrollProps`, `sharedProps`, `rescuedProps`, `liveProps`, reset, `parentWasResolved`, `AlwaysProp` | `Implementado` (subset) + `Parcial` upstream compare | P1-3; `LivePropMetadataFilter`, `MergeLabels`, TCK; Rails/Laravel differences recorded, not full parity |
| `initialDeferredProps`. | `Implementado` (subset). `PageObject` optional field + `CamelizeProps.transformDeferredProps`; not emitted unless caller sets it; no new rendering promise | tested shape in `CamelizePropsTest`; `@inertiajs/core` reads `initialDeferredProps ?? deferredProps` |
| `camelizeProps` | `Implementado`. Unified `CamelizeProps`; recursive `props` + `flash` + `errors`; remap prop-path metadata incl. `initialDeferredProps`; collision rejects | `CamelizePropsTest`; Spring + Quarkus REST + Reactive shared `PageObjectBuilder`; P1-5 |
| `version=""`. | `Parcial`. Currently tested behavior documented; no new semantic | `VersionPolicyTest.versionEmptyStringCurrentlyTestedNotPromisedSemantic`, `missingVersionsAreUntrackedNeverStale`; P2 `version=""` expansion excluded |
| `rescuedProps`. Javadoc corrected: deferred props rescued after error for `<Deferred rescue>`, not generic history | `Implementado` (subset). Code `rescuedProps`, `rescue`, `markRescued`; repo tests | Javadoc corrected; baseline evidence not claiming upstream beyond repo |

### HTTP protocol

| Feature | Status | Evidence / limits |
|---|---|---|
| Redirects external `301/302/303` → `409 + X-Inertia-Location`; internal `301/302` `303`; `307/308`; fragments; safe `Referer` | `Implementado`. Phase 1 + P1-4 | `RedirectClassifier`, `SafeReferer`, `InertiaFilter`, Quarkus filters, tests |
| Empty-200 flash restore + flash across `304`, empty-200, version mismatch | `Implementado`. A-08a + existing | `InertiaFilter*FlashRestore*`, Quarkus tests, `FlashIntegrationTest`; flash restored not duplicated |
| Empty response + Referer + `If-None-Match` + `Vary` + filter order | `Implementado`. P1-4 | `SafeReferer`, `IfNoneMatch`, `VaryHeaders`; ordering tested |
| `If-None-Match`. `*`, lists, `W/`, quoted commas, malformed, weak match, `GET`/`HEAD`→`304`, unsafe match→`412`, framework `If-Match` / `If-Unmodified-Since` precedence | `Implementado`. No `If-Match` comparator added | `IfNoneMatch`, adapters, `InertiaFilterIfNoneMatchUnitTest`, `EtagQuarkusTest`; matching ETag only runs on `200`; framework-processed 412 not overwritten |
| `X-Inertia-Version`. absent/blank = untracked by default; `version-require-client-header=true`; prefetch + non-GET; mismatch `409`. P1-6 | `Implementado`. `VersionPolicy` + adapters + TCK | absent/empty/matching/different; `live_props...` unrelated |
| Precognition. `CONTEXT_ERRORS` before validate fields; `422` + `Precognition`, `Vary`, `204` success; full `propertyPath`; `camelizeProps` | `Implementado`. P1-5 | `ResponseProcessor`, `PrecognitionHandler`, Quarkus mappers, `InertiaVertxHandler`, `CamelizeProps` |
| `QUERY`. Safe method included in `requiresSeeOther`, `supportsInertiaValidation`; external + fragments | `Implementado`. Phase 1 + core `HttpMethodSemantics` | `StateChangingMethodsTest`, `HttpMethodSemantics`, adapters |
| SSR | `Parcial`. sidecar rendering + fallback; `unreachable/timeout/error-status/unknown`; no `browserApi/sourceLocation` locally; `version=""` unrelated | `SsrFailureClassifier`, Spring/Quarkus SSR, `docs/ssr-setup.md`, `docs-site/guide/ssr.md` |
| Live Props | `Parcial`. `LivePropSelection`, `LivePropMetadata`, `LiveChannel` `type/name/params`, reject `live + merge/scroll/...`, `deferred + live`, listener events, client merge preserves omitted | P1-3 + A-02/A-03/A-04; no real broker; no A-07 |
| Big integers | `Parcial`. Spring + Quarkus safe BigInt `$bigint`, `preserveBigIntegers`; BigInt Reactive parity pending unless separately verified | `BigIntSerializer`, `JacksonBigInt`, tests; Phase 4 pending |
| WebFlux | `Excluido`. only Spring MVC + Quarkus REST + Quarkus Reactive | `docs/NOT_SUPPORTED.md` |
| Inertia DevTools Server Protocol (`A-09` / ADR 007) | `Excluido`. no implementation/claims | `docs/adr/007-devtools-exclusion.md`, `docs/NOT_SUPPORTED.md` |
| A-07 typed broadcast API | `Excluido`. no `InertiaBroadcastEvent`, `Live.on`, `LiveEnvelope`, `BroadcastProps`, broker E2E in `0.0.8`; claim `false`. Deferred to `0.0.9` only if not complete per plan | plan track A-07; `docs/OFFICIAL_READINESS.md` |
| P2 optional DX/API | `forgetFlashed`, `InertiaPage.fromHtml`, `$bigint` DSL (`assertBigIntProp`, `assertPropIsNull`) **implementados y probados**; pendientes `withSharedData` y la nueva semántica de `version=""` | per-transport tests |
| Full Laravel / Rails / `@inertiajs/*` parity | `No evaluado`. not inferred; per-feature evidence only | this baseline; no official/certified claim |
| Official upstream adapter listing | `No evaluado`. requires upstream approval; not claimed | `docs/OFFICIAL_READINESS.md` |
