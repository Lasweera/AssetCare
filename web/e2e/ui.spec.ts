import { expect, Page, test } from '@playwright/test';

/**
 * The screens on their own: the API is answered here, so these need only the web server.
 * They check forms, navigation, permissions and narrow screens.
 */
type Sent = { method: string; path: string; body: any };

async function standIn(page: Page, answers: Record<string, unknown>, signedIn = true) {
  const sent: Sent[] = [];
  await page.route('**/api/v1/**', async route => {
    const request = route.request();
    const path = new URL(request.url()).pathname.replace('/api/v1', '');
    const method = request.method();
    if (method !== 'GET' && path !== '/auth/refresh') sent.push({ method, path, body: request.postDataJSON() });
    if (path === '/auth/refresh') {
      return signedIn ? route.fulfill({ json: { accessToken: 'test' } }) : route.fulfill({ status: 401, json: {} });
    }
    const found = answers[`${method} ${path}`] ?? (method === 'GET' ? answers[path] : undefined);
    if (found !== undefined) return route.fulfill({ json: found });
    return method === 'GET' ? route.fulfill({ status: 404, json: { detail: 'Not found' } }) : route.fulfill({ status: 201, body: '' });
  });
  return sent;
}

const account = {
  '/workspaces': [{ id: 'w', name: 'Personal', type: 'PERSONAL', role: 'OWNER' }],
  '/users/me': { displayName: 'Test', theme: 'SYSTEM' },
  '/notifications': { items: [], unread: 0 },
  '/support': [],
};

test('the sign-in form asks for both fields before sending anything', async ({ page }) => {
  const sent = await standIn(page, {}, false);
  await page.goto('/login');
  await page.locator('form').getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByLabel('Email')).toHaveJSProperty('validity.valueMissing', true);
  expect(sent).toHaveLength(0);
});

test('someone who is not signed in is sent to sign in', async ({ page }) => {
  await standIn(page, {}, false);
  await page.goto('/settings');
  await expect(page).toHaveURL(/\/login$/);
});

test('support staff see the requests and nothing else of administration', async ({ page }) => {
  const sent = await standIn(page, {
    ...account,
    '/admin/me': { role: 'SUPPORT' },
    '/admin/support': [{ id: 's1', kind: 'ABUSE', status: 'OPEN', subject: 'Report about a public page', message: 'Mine',
      about: 'Drill', assetId: 'a', from: null, createdAt: '2026-01-02T03:04:05Z' }],
  });
  await page.goto('/admin');
  await expect(page.getByRole('heading', { name: 'Support requests and abuse reports' })).toBeVisible();
  await expect(page.getByRole('heading', { name: /Accounts/ })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Take down page' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Answer' }).click();
  await page.getByLabel('Answer to: Report about a public page').fill('Looking into it');
  await page.getByRole('button', { name: 'Save answer' }).click();
  await expect.poll(() => sent.at(-1)).toEqual(
    { method: 'POST', path: '/admin/support/s1', body: { reply: 'Looking into it', resolved: true } });
});

test('someone without a role gets no administration link', async ({ page }) => {
  await standIn(page, account);
  await page.goto('/settings');
  await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Administration' })).toHaveCount(0);
});

test('a public page can be reported without an account', async ({ page }) => {
  const sent = await standIn(page, { '/public/passports/abc': { name: 'Drill' } }, false);
  await page.goto('/p/abc');
  await page.getByRole('button', { name: 'Report this page' }).click();
  await page.getByLabel('What is wrong').fill('This is my drill');
  await page.getByRole('button', { name: 'Send report' }).click();
  await expect(page.getByRole('status')).toHaveText('Thank you. The report was sent.');
  expect(sent.at(-1)).toEqual({ method: 'POST', path: '/public/passports/abc/report', body: { message: 'This is my drill' } });
});

test('help fits a narrow screen', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 });
  await standIn(page, {
    ...account,
    '/support': [{ id: '1', subject: 'Cannot print the label on the small printer', status: 'RESOLVED',
      reply: 'Choose the small size before printing', createdAt: '2026-01-02T03:04:05Z' }],
  });
  await page.goto('/settings');
  await expect(page.getByRole('heading', { name: 'Help and reports' })).toBeVisible();
  await expect(page.getByText('Choose the small size before printing')).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0);
});

test('home sections can be reordered and hidden', async ({ page }) => {
  const sent = await standIn(page, {
    ...account,
    '/users/me': { displayName: 'Test', theme: 'SYSTEM', homeLayout: null },
    '/workspaces/w/home': { activity: [], added: [], updated: [], frequent: [{ assetId: 'a', assetName: 'Drill' }],
      approvals: [], transfers: [], ownershipCost: [] },
  });
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Frequently opened' })).toBeVisible();
  await page.getByRole('button', { name: 'Arrange home' }).click();
  await page.getByRole('button', { name: 'Move up: Frequently opened' }).click();
  await page.getByRole('checkbox', { name: 'Recent activity' }).uncheck();
  await expect(page.getByRole('heading', { name: 'Recent activity' })).toHaveCount(0);
  await expect(page.getByRole('heading', { level: 2 }).first()).toHaveText('Frequently opened');
  await expect.poll(() => sent.at(-1)?.body.homeLayout).toMatch(/^frequent,attention,due,-activity,/);
});
