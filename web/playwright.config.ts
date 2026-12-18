import { defineConfig } from '@playwright/test';

/**
 * Needs the API on port 3000 with Postgres and Mailpit (see README), and a built web app.
 * The tests create their own account, so they never touch existing data.
 */
export default defineConfig({
  testDir: 'e2e',
  workers: 1,
  use: {
    baseURL: process.env.WEB_URL ?? 'http://localhost:3001',
    trace: 'retain-on-failure',
    // An installed browser, such as msedge, instead of the downloaded Chromium.
    channel: process.env.PW_CHANNEL,
  },
  webServer: {
    command: 'npm run start',
    url: 'http://localhost:3001/login',
    reuseExistingServer: true,
  },
});
