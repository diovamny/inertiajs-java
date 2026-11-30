# Migrating clients from Inertia v1/v2 to v3

`inertiajs-java` is **v3-only**. It deliberately does not reproduce the
v1/v2 bootstrap (`<div id="app" data-page="...">`), which duplicated the page
object into an HTML attribute and made escaping harder. If your frontend still
uses `@inertiajs/inertia` v0.x or `@inertiajs/*` v1/v2, upgrade it before
adopting this adapter.

## 1. Upgrade npm packages

```bash
npm install @inertiajs/vue3@^3.0      # Vue 3
# or
npm install @inertiajs/react@^3.0     # React 19
# or
npm install @inertiajs/svelte@^3.0    # Svelte 5
npm install @inertiajs/vite@^3.0
```

Remove the legacy umbrella package `@inertiajs/inertia` and the old framework
adapters (`@inertiajs/inertia-vue3`, `@inertiajs/inertia-react`,
`@inertiajs/inertia-svelte`).

## 2. Replace the bootstrap

Legacy v1/v2:

```html
<div id="app" data-page='{"component":"Users/Index", ...}'></div>
```

v3 (what this adapter emits):

```html
<div id="app"></div>
<script type="application/json" data-page="app">
  {"component":"Users/Index", ...}
</script>
```

Your `app.ts`/`app.tsx` keeps using `createInertiaApp` from the official v3
client. The server owns the page object; the client reads it from the script
tag. A `<div data-page=...>` in your root template is rejected at render time
with `InertiaLegacyTemplateException`.

## 3. Version header

The v3 client sends `X-Inertia-Version` on every visit. The adapter computes it
from `inertia.version-strategy` (`sha256`, `vite-manifest` or `custom`). During
migration, pin a stable value with `inertia.version-custom` so stale-version
`409` responses do not surprise your users.

## 4. Replace local state tricks with modern props

| v1/v2 workaround | v3 counterpart |
|---|---|
| Fetch extra data in `onMounted` | `inertia.defer(...)` / deferred props |
| Client-side merge of paginated arrays | `inertia.merge(...)` with `matchPropsOn` |
| Manual “show once” flags | `inertia.once(...)` |
| Manual infinite-scroll state | `inertia.scroll(...)` |
| Re-validating on blur with custom axios | Precognition (`useForm().validate()`) |

These features are part of the v3 wire contract and are certified by the TCK.

## 5. Validation and CSRF

- The adapter emits `XSRF-TOKEN` and validates `X-XSRF-TOKEN` on Inertia
  visits; failed visits return `303 + flash`, not `419`.
- Non-Inertia requests pass through by default; native Spring/Quarkus security
  owns them. See [CSRF policy](configuration.md).
- Validation errors use `errors` props, named bags and `Vary: Precognition`.

## Checklist

- [ ] `@inertiajs/*` packages are 3.x and no v0/v1 umbrella remains.
- [ ] Root template has an empty `<div id="app"></div>` plus the JSON script tag.
- [ ] `inertia.version-custom` is pinned during the cutover.
- [ ] Deferred/merge/once props replace bespoke client state.
- [ ] Playwright E2E covers login, partial reloads and validation after the switch.
