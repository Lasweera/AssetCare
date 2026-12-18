import { APIRequestContext, expect, Page, test } from '@playwright/test';
import { createHmac } from 'node:crypto';

const mail = process.env.MAILPIT_URL ?? 'http://localhost:8025';
// Set E2E_EMAIL to the API's ADMIN_EMAILS to include the administration test.
const email = process.env.E2E_EMAIL ?? `e2e-${Date.now()}@example.test`;
let secret = '';
const password = 'browser-test-password-1';

/** The link in the confirmation mail, read from the local mail catcher. */
async function confirmationLink(request: APIRequestContext) {
  await expect.poll(async () => (await (await request.get(`${mail}/api/v1/search?query=to:${email}`)).json()).messages_count,
    { timeout: 20_000 }).toBeGreaterThan(0);
  const found = await (await request.get(`${mail}/api/v1/search?query=to:${email}`)).json();
  const message = await (await request.get(`${mail}/api/v1/message/${found.messages[0].ID}`)).json();
  const link = new URL((message.Text as string).match(/https?:\/\/\S+verify-email\S+/)![0]);
  return link.pathname + link.search + link.hash;
}

/** What an authenticator app would show now for this key. */
function authenticatorCode(secret: string) {
  const bits = [...secret.replace(/[^A-Z2-7]/g, '')]
    .map(c => 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'.indexOf(c).toString(2).padStart(5, '0')).join('');
  const key = Buffer.from(bits.match(/.{8}/g)!.map(b => parseInt(b, 2)));
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30_000)));
  const mac = createHmac('sha1', key).update(counter).digest();
  return String((mac.readUInt32BE(mac[19] & 15) & 0x7fffffff) % 1_000_000).padStart(6, '0');
}

async function signIn(page: Page) {
  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.locator('form').getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible();
}

test.describe.serial('a new person', () => {
  test('creates an account and confirms their email', async ({ page, request }) => {
    await page.goto('/login');
    await page.getByRole('button', { name: 'Create account' }).click();
    await page.getByLabel('Your name').fill('Browser Test');
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Password').fill(password);
    await page.locator('form').getByRole('button', { name: 'Create account' }).click();
    await expect(page.getByRole('status')).toBeVisible();
    await page.goto(await confirmationLink(request));
    await page.getByRole('button', { name: /confirm/i }).click().catch(() => {});
    await signIn(page);
  });

  test('adds an asset and records its warranty', async ({ page }) => {
    await signIn(page);
    await page.goto('/assets/new');
    await page.getByLabel('Name').first().fill('Test fridge');
    await page.getByRole('button', { name: 'Save asset' }).click();
    await expect(page.getByRole('heading', { name: 'Test fridge' })).toBeVisible();
    await page.getByRole('tab', { name: 'Warranty' }).click();
    await page.getByRole('button', { name: 'Add', exact: true }).click();
    await page.getByLabel('Name').fill('Maker warranty');
    await page.getByLabel('Type').selectOption('MANUFACTURER');
    await page.getByRole('button', { name: 'Add warranty' }).click();
    await expect(page.getByRole('cell', { name: 'Maker warranty' })).toBeVisible();
  });

  test('can read the app in Sinhala and go back', async ({ page }) => {
    await signIn(page);
    await page.getByRole('combobox', { name: 'Language' }).selectOption('si');
    await expect(page.getByRole('link', { name: 'වත්කම්' })).toBeVisible();
    await page.getByRole('combobox', { name: 'භාෂාව' }).selectOption('en');
    await expect(page.getByRole('link', { name: 'Assets' })).toBeVisible();
  });

  test('publishes service history on the label page', async ({ page, browser }) => {
    await signIn(page);
    await page.goto('/assets');
    await page.getByRole('link', { name: 'Test fridge' }).first().click();
    await page.getByRole('tab', { name: 'Inspections' }).click();
    await page.getByRole('button', { name: 'Add', exact: true }).first().click();
    await page.getByLabel('Condition').selectOption('GOOD');
    await page.getByLabel('Observations').fill('a private remark');
    await page.locator('form').getByRole('button', { name: /inspection/i }).click();
    await expect(page.getByRole('cell', { name: 'Good' }).first()).toBeVisible();

    await page.getByRole('tab', { name: 'Sharing' }).click();
    await page.getByRole('button', { name: 'New code' }).click();
    await page.getByLabel(/Anyone who scans it/).check();
    await page.getByLabel('History').check();
    await page.locator('form').getByRole('button', { name: 'Create code' }).click();
    const url = await page.getByText(/\/p\/[\w-]+/).first().innerText();

    const stranger = await (await browser.newContext()).newPage();
    await stranger.goto(new URL(url.trim()).pathname);
    await expect(stranger.getByRole('heading', { name: 'Service history' })).toBeVisible();
    await expect(stranger.getByText('Inspection recorded')).toBeVisible();
    await expect(stranger.getByText('a private remark')).toHaveCount(0);
  });

  test('changes the theme and allows phone notifications', async ({ page }) => {
    await signIn(page);
    await page.goto('/settings');
    await page.getByLabel('Theme').selectOption('DARK');
    await page.getByRole('button', { name: 'Save display settings' }).click();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
    await page.getByRole('button', { name: 'Allow' }).click();
    await expect(page.getByRole('button', { name: 'Withdraw' })).toBeVisible();
  });

  test('turns on two-step sign-in and is then asked for a code', async ({ page }) => {
    await signIn(page);
    await page.goto('/settings');
    const card = page.locator('section', { has: page.getByRole('heading', { name: /Two-step sign-in/ }) });
    await card.getByLabel('Password').fill(password);
    await card.getByRole('button', { name: 'Set up' }).click();
    secret = await card.locator('code').innerText();
    await card.getByLabel('Code').fill(authenticatorCode(secret));
    await card.getByRole('button', { name: 'Turn on' }).click();
    await expect(card.getByText('Save these recovery codes now.')).toBeVisible();

    await page.getByRole('button', { name: 'Sign out' }).first().click();
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Password').fill(password);
    await page.locator('form').getByRole('button', { name: 'Sign in' }).click();
    await expect(page.getByLabel('Authenticator code')).toBeVisible();
  });

  test('reaches administration once two-step sign-in is on', async ({ page }) => {
    test.skip(!process.env.E2E_EMAIL, 'the API has to list this address in ADMIN_EMAILS');
    test.setTimeout(90_000);
    // Each code works once, so wait for the next one.
    await page.waitForTimeout(30_000 - (Date.now() % 30_000) + 500);
    await page.goto('/login');
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Password').fill(password);
    await page.locator('form').getByRole('button', { name: 'Sign in' }).click();
    await page.getByLabel('Authenticator code').fill(authenticatorCode(secret));
    await page.locator('form').getByRole('button', { name: 'Sign in' }).click();
    await page.getByRole('link', { name: 'Administration' }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'Administration' })).toBeVisible();
    await expect(page.getByRole('cell', { name: email }).first()).toBeVisible();
    await page.screenshot({ path: 'test-results/admin.png', fullPage: true });
  });

  test('is told why a wrong password fails', async ({ page }) => {
    await page.goto('/login');
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Password').fill('not the password');
    await page.locator('form').getByRole('button', { name: 'Sign in' }).click();
    await expect(page.getByRole('alert').filter({ hasText: /./ })).toBeVisible();
  });
});
