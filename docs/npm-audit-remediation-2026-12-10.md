# npm audit remediation — 2026-12-10

## Scope

This report covers the **root** `package-lock.json`, which contains the
documentation tooling (VitePress, Mermaid and their transitive dependencies).
It does not cover the Java runtime adapters, and it is not a security audit of
the adapter code.

`docs-site/` is not a separate npm package: it has no `package.json` and no
`package-lock.json`. The audited unit is the repository root. Running
`npm audit --prefix docs-site` fails with `ENOLOCK` by design, not because the
site is unaudited.

## Before

`npm audit` on the root lockfile reported **6 vulnerabilities**:

| Package | Severity | Source |
|---|---|---|
| `vite` | high + moderate + low | Vite `5.4.21` pulled by VitePress `1.6.4` (`vite: ^5.4.14`) |
| `vitepress` | moderate | Depends on vulnerable `vite` |
| `vitepress-plugin-mermaid` | moderate | Depends on vulnerable `vitepress` |
| `esbuild` | moderate | `0.21.5` pulled by Vite `5.4.21` |
| `katex` | low | KaTeX `0.16.47` pulled by Mermaid `11.17.2` (`katex: ^0.16.47`) |
| `mermaid` | low | Depends on vulnerable `katex` |

Totals: **2 low, 3 moderate, 1 high, 0 critical**.

## Change

`package.json` now pins two transitive dependencies through `overrides`:

```json
"overrides": {
  "source-map-js": "1.2.2",
  "dompurify": "3.5.1",
  "vite": "6.4.6",
  "katex": "0.19.1"
}
```

- `vite@6.4.6` uses `esbuild: ^0.25.0` and removes the vulnerable Vite 5 /
  esbuild 0.21 chain. VitePress stays on the stable `1.6.4` line.
- `katex@0.19.1` is outside the vulnerable `0.11.0 - 0.18.1` range. Mermaid
  loads KaTeX dynamically only when a diagram contains `$$...$$` math; the
  documentation's only Mermaid diagram is a sequence diagram without math.
- The existing `source-map-js` and `dompurify` overrides are unchanged.

No `npm audit fix --force` was used. No Mermaid `11 -> 12` breaking upgrade was
performed. No VitePress 2 alpha upgrade was used.

## Verification

Local Windows, on branch `release-0.0.8`:

```text
npm install             -> 0 vulnerabilities
npm audit               -> 0 vulnerabilities
npm run docs:build      -> build complete; SEO/GEO and claims guards OK
Playwright smoke        -> Mermaid SVG rendered; no console/page errors
Playwright crawl        -> 38/38 generated pages HTTP 200; no console errors
```

## Caveats

- `vite` is intentionally pinned outside VitePress `1.6.4`'s declared
  `^5.4.14` range. The combination is verified by the docs build and the
  browser crawl on this checkout, but it is a transitive override, not an
  upstream-supported pairing. Revisit when VitePress 2 is stable or when a
  VitePress 1.x release accepts a patched Vite.
- `katex` is intentionally pinned outside Mermaid `11.17.2`'s declared
  `^0.16.47` range. The current diagram does not use KaTeX; re-test if math
  labels are added.
- This is a local audit. Re-run `npm audit` on the tagged SHA in CI and keep
  the result at zero before publishing.
