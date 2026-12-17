# Rollback drill (E03)

A rehearsal, not a wish: how a consumer rolls 0.0.8 back to the last stable
release, and how each behavioural change is reverted without losing the rest of
the fixes.

## Scope of this drill

- **Adapter version:** `release-0.0.8` → `release-0.0.7` (the last published
  release line; see the `0.0.7` tags).
- **Consumers:** the generated starters and the `examples/` apps. They declare
  `io.github.diovamny.*:*:0.0.8` in their POMs, so a rollback is a version change
  in the consumer's POM, not a code change.
- **This repository:** nothing is rolled back. The drill is written so the
  repository's own fixes stay intact while a consumer moves back; that is what
  "reversible per behaviour" means.

## Drill 1 · Consumer rolls back the dependency

```bash
# In the consumer repository
mvn versions:set -DnewVersion=0.0.7   # or edit the io.github.diovamny dependency
mvn -q verify
```

**Expected result:** the consumer compiles and its green tests stay green, because
0.0.8 did not change any public method signature used by the examples/starters
(verified by `docs/testing-utilities-parity.md` and the six example READMEs).

**Result recorded:** NOT RUN in this environment — no consumer repository is
pinned here to roll back, and a rollback rehearsal against a hypothetical
consumer is not evidence. The command above is the procedure, not a result.

## Drill 2 · Additive opt-in rollback (no code change)

| Change | Revert switch | Effect |
| --- | --- | --- |
| Flash no longer mirrored into `props` | `inertia.flash-mirror-props=true` | Older readers of `props.message` work again; `page.flash` stays the single source |
| Prop failures propagate to the error handler | Declare the prop with `inertia.rescue(key)` | The failure is omitted from the page and reported once, never breaking the visit |
| SSR cache keyed by identity | `inertia.ssr-cache-enabled=false` | Caching is off entirely, at the cost of one sidecar call per request |
| Strict version mode | `inertia.version-require-client-header=false` | Missing `X-Inertia-Version` is tolerated again; explicit mismatches still 409 |
| camelCase conversion | `inertia.camelize-props=false` | Original snake_case keys are emitted, client-side adaptation required |

Each switch is documented in `docs/configuration.md` and `docs/migration.md`.

## Drill 3 · Per-behaviour revert inside the library

If one behaviour regresses, the change is isolated by file, not by version:

| Finding | Primary file(s) | Reverting it touches |
| --- | --- | --- |
| H01 | `spring-inertia/.../mvc/InertiaFilter.java` | `InertiaFilterScopeUnitTest`, `InertiaFilterEmpty200FlashRestoreIntegrationTest` |
| H02/H04/H05/H09 | `inertia-core/.../protocol/{PropPathMapper,PartialFilter}.java` | `H02H05QuarkusRegressionTest`, `H04H05RegressionSpringTest`, core tests |
| H03 | `inertia-core/.../protocol/FlashPolicy.java`, both adapters | `FlashDataUnitTest`, `FlashIntegrationTest` |
| H06 | `inertia-core/.../protocol/{VersionPolicy,PublicUrl}.java` | `H06VersioningSpringIntegrationTest`, `H06VersioningQuarkusUnitTest` |
| H07 | both `PageObjectBuilder.java`, `SsrFailureClassifier` | `ProvidesInertiaPropertiesUnitTest`, `P1LazyPropsQuarkusTest`, `FeatureMetadataIntegrationTest` |
| H08 | `inertia-core/.../protocol/FlashPolicy.java` | `H02H03H08RegressionIntegrationTest` |
| H10 | both `OncePropRegistry.java` + `HtmlRenderer` | `OncePropsIntegrationTest`, `P1LazyPropsSpringTest` |
| A03 | `SsrHandler`, `SsrResponseCache`, `HtmlRenderer` | `SsrHandlerBreakerTest`, `SsrCacheIdentitySpringTest`, `HtmlRendererUnitTest` |

The invariant is that reverting one of these lines reverts exactly one finding's
behaviour; the shared core policies mean a Quarkus or Spring revert is a single
module change.

## Drill 4 · The four rollback gates that must be re-run after any revert

1. `npm run verify:metadata` — versions, clients, PIT floors, matrix, guards.
2. `./mvnw -pl spring-inertia -am test` and the Quarkus subset — 376 green tests
   on `spring-inertia`; the Quarkus suite is run per class because the full
   reactor exceeds 30 minutes on a workstation.
3. `npm run test:scripts` — 31 script tests (evidence generator negatives
   included).
4. `node scripts/generate-release-summary.mjs` — regenerated from the specs, and
   it fails closed if `docs/protocol-compatibility.md` disagrees.

A revert that breaks any of the four is not a rollback; it is a regression.

## What this drill does NOT claim

No consumer repository was rolled back here, and no native binary was built. The
commands and the expected outcomes above are the procedure; their execution
belongs to the release gate, and the artifacts are attached by CI (see
`docs/ssr-runtime-evidence.md`). Nothing here is presented as a result that was
not observed.
