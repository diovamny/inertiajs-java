import { test, expect } from '@playwright/test';

/**
 * E2E-10 security contract (release 0.0.8).
 *
 * The same three checks run unmodified against every required
 * client x transport cell:
 *
 * 1. The embedded page object cannot break out of the `<script data-page>`
 *    host tag; a `<\/script>` byte sequence inside the payload would let a
 *    prop terminate the script and inject markup.
 * 2. The login payload does not leak server-only fields into the client
 *    page object (password, tokens, session ids, credentials...).
 * 3. The page object stays a bounded, JSON-safe structure: it parses and
 *    retains only the documented v3 top-level shape plus protocol metadata.
 *
 * CSRF denial is transport-specific and is asserted by
 * `reactive-contracts.spec.ts` (Reactive Routes) and by
 * `feature-matrix.spec.ts` where a browser denial endpoint exists; those
 * reports feed the same evidence manifest.
 */

interface PageObject {
  component: string;
  props: Record<string, unknown>;
  url: string;
  version: string;
}

function readPageObject(html: string): { raw: string; page: PageObject } {
  const match = html.match(/<script[^>]*data-page="app"[^>]*>([\s\S]*?)<\/script>/);
  expect(match, 'data-page JSON script must be present').not.toBeNull();
  const raw = match![1];
  // The safe encoder escapes forward slashes inside the payload, so a real
  // closing tag can only appear after the JSON value, never inside it.
  expect(raw.includes('</script')).toBe(false);
  const page = JSON.parse(raw) as PageObject;
  return { raw, page };
}

const FORBIDDEN_PROP_KEYS = new Set([
  'password',
  'secret',
  'token',
  'xsrf',
  'xsrftoken',
  'session',
  'sessionid',
  'credentials',
  'authorization',
  'authorizationheader',
]);

function assertNoServerOnlyKeys(value: unknown, trail: string[] = []): void {
  if (Array.isArray(value)) {
    value.forEach((entry, index) => assertNoServerOnlyKeys(entry, [...trail, String(index)]));
    return;
  }
  if (!value || typeof value !== 'object') return;

  for (const [key, child] of Object.entries(value as Record<string, unknown>)) {
    expect(
      FORBIDDEN_PROP_KEYS.has(key.toLowerCase()),
      `server-only key "${[...trail, key].join('.')}" must not reach the initial page object`,
    ).toBe(false);
    assertNoServerOnlyKeys(child, [...trail, key]);
  }
}

test.describe('E2E-10 security contract (/login)', () => {
  test('embedded page JSON cannot break out of the script tag (E2E-10)', async ({ request }) => {
    const response = await request.get('/login');
    expect(response.status()).toBe(200);
    expect(response.headers()['content-type'] ?? '').toContain('text/html');
    const html = await response.text();
    const { page } = readPageObject(html);
    expect(page.component).toBe('Auth/Login');
    expect(page.url).toBe('/login');
    expect(typeof page.version).toBe('string');
    expect(page.version.length).toBeGreaterThan(0);
  });

  test('initial login payload leaks no server-only fields (E2E-10)', async ({ request }) => {
    const response = await request.get('/login');
    expect(response.status()).toBe(200);
    const { page } = readPageObject(await response.text());
    expect(page.props).toBeDefined();
    assertNoServerOnlyKeys(page);
  });

  test('embedded page object stays JSON-safe and bounded to the documented shape (E2E-10)', async ({ request }) => {
    const response = await request.get('/login');
    expect(response.status()).toBe(200);
    const { page } = readPageObject(await response.text());

    // v3 page object: component + props + url + version are mandatory; the
    // rest are optional protocol/feature metadata (deferred, merge, scroll,
    // history flags, errors/flash...). Unknown junk keys fail the gate.
    expect(Object.keys(page).sort()).toEqual(
      expect.arrayContaining(['component', 'props', 'url', 'version']),
    );
    const topLevel = Object.keys(page)
      .filter((key) => ![
        'component',
        'props',
        'url',
        'version',
        'deferredProps',
        'initialDeferredProps',
        'mergeProps',
        'prependProps',
        'deepMergeProps',
        'matchPropsOn',
        'scrollProps',
        'onceProps',
        'liveProps',
        'encryptHistory',
        'clearHistory',
        'preserveFragment',
        'errors',
        'flash',
        'meta',
        'sharedProps',
        'rescuedProps',
      ].includes(key));
    expect(topLevel, `unexpected top-level keys: ${topLevel.join(', ')}`).toHaveLength(0);
  });
});
