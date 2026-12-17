# Configuration Reference

All settings live under the `inertia` prefix in `application.properties`
(Spring Boot and Quarkus alike). The last column shows which adapter supports
each property.

| Property | Default | Spring | Quarkus | Description |
|---|---|---|---|---|
| `inertia.root-template` | `index.html` | ✅ | ✅ | Root HTML template resolved from the classpath (`templates/`). |
| `inertia.template-cache-enabled` | `true` | ✅ | ✅ | Cache the root template in memory (disable in dev for live reload). |
| `inertia.ssr-enabled` | `false` | ✅ | ✅ | Render pages through the Node.js SSR sidecar (see [ssr](ssr-setup.md)). |
| `inertia.ssr-url` | Spring: `http://localhost:13714/render` · Quarkus: `http://localhost:13714` | ✅ | ✅ | SSR endpoint (validated at startup by `SsrEndpointPolicy`; see [ssr](ssr-setup.md#trust-boundary)). |
| `inertia.ssr-remote-enabled` | `false` | ✅ | ✅ | Allow a remote (non-localhost) sidecar. Remote additionally requires `https` + `ssr-allowed-hosts`. |
| `inertia.ssr-allowed-hosts` | _(empty)_ | ✅ | ✅ | Comma-separated allowlist of remote SSR hosts (host only, case-insensitive). |
| `inertia.ssr-exclude-paths` | _(empty)_ | ✅ | ✅ | Comma-separated paths excluded from SSR (fall back to client rendering). |
| `inertia.ssr-connect-timeout` | `5s` | ✅ | ✅ | SSR HTTP connect timeout. |
| `inertia.ssr-read-timeout` | `10s` | ✅ | ✅ | SSR HTTP read timeout. |
| `inertia.version-strategy` | `sha256` | ✅ | ✅ | Asset version: `sha256`, `vite-manifest`, or fixed via `version-custom`. Precedence: `version-custom` > `vite-manifest` > `sha256` > fallback. |
| `inertia.version-custom` | _(unset)_ | ✅ | ✅ | Fixed version string; wins over the strategy when set. |
| `inertia.version-require-client-header` | `false` | ✅ | ✅ | Opt-in strict asset-version policy. `false` (default, compatible mode): an absent or blank `X-Inertia-Version` means "not reported" and never triggers a mismatch on its own. `true` (strict mode): a GET Inertia request against a server that has a version is treated as stale when the header is absent or blank, so the client is sent to a full document load (`409 + X-Inertia-Location`). A non-GET request never answers `409`; the follow-up GET compares again. |
| `inertia.server-origin` | _(unset)_ | ✅ | ✅ | Public origin used to build the absolute `X-Inertia-Location` of a version conflict, e.g. `https://app.example.com`. Empty (default) resolves it from the request, which already reflects the trusted-proxy configuration of the framework (Spring Boot `server.forward-headers-strategy`, Quarkus `X-Forwarded-*`). |
| `inertia.encrypt-history` | `false` | ✅ | ✅ | The client must encrypt history state. |
| `inertia.clear-history` | `false` | ✅ | ✅ | Ask the client to clear history state on the next visit. |
| `inertia.camelize-props` | `false` | ✅ | ✅ | Convert snake_case prop keys to camelCase (`first_name` → `firstName`). |
| `inertia.bigint-enabled` | `false` | ✅ | ✅ | Serialize unsafe 64-bit integers (and `BigInteger` values beyond 2^53 − 1) as `{"$bigint":"..."}` markers plus `preserveBigIntegers: true` on the page. Can be overridden per response with `inertia.preserveBigIntegers(true/false)`. |
| `inertia.guardrails.jpa.mode` | `warn` | ✅ | ✅ | Diagnostic guardrail for raw JPA entities/proxies in props: `warn`, `error` or `disabled`. See [props security](props-security-guide.md). |
| `inertia.guardrails.jpa.depth` | `shallow` | ✅ | ✅ | `shallow` inspects root props; `recursive` walks nested maps, collections and records. |
| `inertia.guardrails.jpa.max-depth` | `5` | ✅ | ✅ | Maximum nesting depth in recursive mode (1-10). |
| `inertia.guardrails.jpa.collection-sample-limit` | `5` | ✅ | ✅ | Elements sampled per collection in recursive mode (1-100). |
| `inertia.csrf-enabled` | `true` | ✅ | ✅ | XSRF-TOKEN cookie synchronization. Invalid Inertia visits fail with `303` + `Location` + flash on all transports. |
| `inertia.security.non-inertia-csrf-action` | `pass-through` | ✅ | ✅ | Non-Inertia state-changing requests pass through on all transports; `reject-419` is an opt-in for Quarkus reactive pre-handlers. |
| `inertia.root-view` | _(unset)_ | ✅ | ✅ | Explicit view name for the root view; defaults to `root-template`. |
| `inertia.flash-keys` | _(empty)_ | ✅ | ✅ | Comma-separated session keys flashed with every page. Validation `errors` are always projected (they are never dropped by this allowlist). |
| `inertia.flash-mirror-props` | `false` | ✅ | ✅ | Legacy compatibility: also mirror flashed messages into `page.props`. Messages are otherwise delivered only in `page.flash` and validation errors only in `page.props.errors`. |
| `inertia.session.enabled` | `true` | ➖ | ✅ | Quarkus only: auto-register a Vert.x `SessionHandler` for flash and session-based CSRF. Set `false` (WARN at startup) when the application registers its own `SessionHandler`. Spring requires nothing: the HTTP session is available out of the box. |
| `inertia.always-include-errors` | `true` | ✅ | ✅ | Always inject validation `errors` into props (Laravel-compatible). |
| `inertia.validation.all-errors` | `false` | ✅ | ✅ | Multi-message errors: `false` = legacy `Map<field,message>`; `true` = `Map<field,List<message>>` ordered arrays (Inertia `withAllErrors` parity) in flash, bags and Precognition 422. Explicit `withValidationErrors`/`withErrorMessages` always emit arrays. |
| `inertia.error-status` | `500` | ✅ | ✅ | HTTP status used for error pages. |
| `inertia.error-component` | `ErrorPage` | ✅ | ✅ | Component rendered for error pages. |
| `inertia.error-details-enabled` | `false` | ✅ | ✅ | Include exception details in error responses (development only). |
| `inertia.max-page-bytes` | `33554432` (32 MiB) | ✅ | ✅ | Max serialized page size; larger pages fail closed with `413` (`-1` disables). |
| `inertia.page-size-warning-bytes` | `2097152` (2 MiB) | ✅ | ✅ | Early warning threshold; emits `[INERTIA-PERF-WARN]` before the hard limit (`-1` disables). |
| `inertia.lazy-etag-enabled` | `true` | ✅ | ✅ | ETag / `304` handling. |
| `inertia.use-qute` | `false` | ➖ | ✅ | Quarkus only: render the root template with Qute (needs `quarkus-qute`). |
| `inertia.convention-routing-enabled` | `false` | ✅ | ✅ | Auto-resolve component names by convention. |
| `inertia.convention-routing-prefix` | _(empty)_ | ✅ | ✅ | Prefix prepended to auto-resolved component names. |

Both adapters read `inertia.clear-history` (default `false`). The per-request
API overrides the global value: `setClearHistory(boolean)` in Spring and
`clearHistory(boolean)` in Quarkus. Passing `false` disables a global `true`
for that response. The same precedence applies to `inertia.encrypt-history`.

Example:

```properties
inertia.root-template=index.html
inertia.version-custom=1.0.0
inertia.ssr-enabled=false
inertia.csrf-enabled=true
inertia.convention-routing-enabled=true
inertia.convention-routing-prefix=Pages/
```

## Per-visit API

Most flags can also be set per request from a controller:

```java
// Spring
inertia.setVersion("abc123");
inertia.setEncryptHistory(true);
inertia.setClearHistory(true);
inertia.flash("success", "Saved.");

// Quarkus (same names on the reactive facade)
inertia.setVersion("abc123");
inertia.setEncryptHistory(true);
inertia.flash("success", "Saved.");
```

## BigInt & large numbers

JSON numbers beyond `Number.MAX_SAFE_INTEGER` (2^53 − 1) lose precision in
JavaScript. With `inertia.bigint-enabled=true` every unsafe `long`/`BigInteger`
travels as a `{"$bigint":"..."}` marker and the page carries
`preserveBigIntegers: true`, so the official clients revive it as a native
`BigInt`. Safe values always stay plain numbers.

You can enable it per response instead of globally (Laravel
`preserveBigIntegers()` / Rails `preserve_big_integers` parity); precedence is
request override > page flag > global flag:

```java
// Spring — before rendering
inertia.preserveBigIntegers(true);

// Spring — fluent, after rendering (re-serializes the response)
return ((InertiaRender) inertia.render("Orders/Show", Map.of("id", order.id())))
    .preserveBigIntegers();

// Opt out for a single response while the global flag is on
inertia.preserveBigIntegers(false);

// Quarkus (reactive facade)
inertia.preserveBigIntegers(true);
return inertia.render("Orders/Show", Map.of("id", order.id()));
```

Typed results opt in through the factory:

```java
return InertiaPageResult.of("Orders/Show", Map.of("id", id), true);
```

## Props model

Shared, optional, deferred, once, merge and scroll props are covered in
[shared data and props](shared-data-and-props.md); root-template data in
[view data](viewdata-guide.md).
