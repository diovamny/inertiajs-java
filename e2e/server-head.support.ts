import { test, expect, type Page } from '@playwright/test';

/**
 * Shared serverHead contract: the adapter publishes escaped HTML strings with
 * data-inertia keys, and the official client (Vue/React/Svelte 3.11.0) applies
 * them to document.head on a document visit. The wire payload is asserted too,
 * so a client-side filtering regression cannot pass unnoticed.
 */
export interface HeadTarget {
  client: string;
  path: string;
  expectedTitle: string;
  expectedDescription: string;
  login?: boolean;
}

async function login(page: Page): Promise<void> {
  await page.goto('/login');
  await expect(page.locator('#email')).toBeVisible({ timeout: 30000 });
  await page.locator('#password').fill('password');
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page).not.toHaveURL(/\/login$/, { timeout: 30000 });
}

export function registerServerHeadContract(target: HeadTarget): void {
  test(`${target.client}: serverHead strings are applied to document.head`, async ({ page }) => {
    if (target.login) {
      await login(page);
    }

    const payload = await page.request.get(target.path, {
      headers: { 'X-Inertia': 'true' },
    });
    expect(payload.ok()).toBeTruthy();
    const body = await payload.json();
    const head = body.props?.head;
    expect(Array.isArray(head)).toBeTruthy();
    expect(head).toContain(`<title data-inertia="title">${target.expectedTitle.replace(/ - Ping CRM$| - Inertia Kitchen Sink$/, '')}</title>`);
    expect(head.some((entry: string) => entry.includes(`content="${target.expectedDescription}"`))).toBeTruthy();
    expect(head.every((entry: string) => typeof entry === 'string')).toBeTruthy();

    await page.goto(target.path);
    await expect.poll(() => page.title(), { timeout: 20000 }).toBe(target.expectedTitle);
    await expect.poll(
      () => page.locator('meta[name="description"]').getAttribute('content'),
      { timeout: 20000 },
    ).toBe(target.expectedDescription);

    const keys = await page.locator('[data-inertia]').evaluateAll(
      (elements) => elements.map((el) => el.getAttribute('data-inertia')),
    );
    // Vue's title renderer uses data-inertia="" while React/Svelte emit
    // data-inertia="title"; document.title above is the authoritative check.
    expect(keys).toContain('meta-description');
    expect(new Set(keys).size).toBe(keys.length);
  });
}
