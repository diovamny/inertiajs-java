import { test, expect, type Page } from '@playwright/test';

/**
 * Real-time Live Props: a broker event triggers an automatic partial reload
 * through the official Inertia client, with no manual router call in the test.
 *
 * SIMULATION, NOT REAL DELIVERY. This spec delivers the event with a
 * `BroadcastChannel` the test itself opens, so the transport layer of the real
 * application is not exercised and the `live-props-broker-real` release-gate
 * claim stays off (docs/release-gates.yml). A real-delivery proof must
 * publish from the server and observe the official client subscribing over
 * the application's own transport; see
 * spring-inertia LivePropsPublisherSpringIntegrationTest for the server side
 * of that contract.
 */
const LIVE_PATH = '/features/live-props';

async function login(page: Page): Promise<void> {
  await page.goto('/login');
  await expect(page.locator('#email')).toBeVisible({ timeout: 30000 });
  await page.locator('#password').fill('password');
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page).not.toHaveURL(/\/login$/, { timeout: 30000 });
}

test('broker event refreshes the live prop automatically', async ({ page }) => {
  await login(page);
  await page.goto(LIVE_PATH);

  const badge = page.getByTestId('live-stock-count');
  await expect(badge).toBeVisible({ timeout: 30000 });
  const before = Number((await badge.textContent())?.trim() ?? '0');
  expect(before).toBeGreaterThan(0);

  // Mutate the server value without touching the client router. The request
  // context shares cookies with the page, so echo XSRF-TOKEN explicitly (the
  // official client does the same for every state-changing visit).
  const cookies = await page.context().cookies();
  const xsrf = decodeURIComponent(cookies.find((c) => c.name === 'XSRF-TOKEN')?.value ?? '');
  const update = await page.request.post('/api/simulate-stock-update', {
    headers: {
      'X-Inertia': 'true',
      'X-XSRF-TOKEN': xsrf,
      Referer: new URL(LIVE_PATH, page.url()).href,
    },
    maxRedirects: 0,
  });
  expect([302, 303]).toContain(update.status());
  // The demo throttles the live-prop resolver at 2000 ms; wait out the cached
  // window so the broker-triggered partial reload observes the new value.
  await page.waitForTimeout(2500);

  const partial = page.waitForResponse((response) =>
    response.url().includes(LIVE_PATH)
    && response.request().headers()['x-inertia'] === 'true'
    && (response.request().headers()['x-inertia-partial-data'] ?? '').includes('stockCount'),
  { timeout: 30000 });

  await page.evaluate(() => {
    const channel = new BroadcastChannel('inertia-live-props');
    channel.postMessage({ event: 'StockUpdated' });
    channel.close();
  });

  expect((await partial).ok()).toBeTruthy();
  await expect.poll(async () => Number((await badge.textContent())?.trim() ?? '0'), {
    timeout: 15000,
  }).toBeGreaterThan(before);
});
