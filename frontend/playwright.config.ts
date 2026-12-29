import { defineConfig, devices } from '@playwright/test';

/**
 * End-to-end tests drive a real browser against a complete OpsDesk stack (frontend, backend and database).
 * They create their own tickets and use the demo accounts of the development seed.
 *
 *   E2E_BASE_URL        where the app is served; default http://localhost:4200 (`npm start`, which proxies /api)
 *   E2E_SEED_PASSWORD   the OPSDESK_SEED_PASSWORD the backend was started with
 *
 * See docs/development.md for how to start the stack and run them.
 */
export default defineConfig({
  testDir: './e2e',
  testMatch: '**/*.e2e.ts',
  fullyParallel: false,
  workers: 1,
  retries: process.env['CI'] ? 1 : 0,
  timeout: 60_000,
  expect: { timeout: 10_000 },
  reporter: process.env['CI'] ? [['github'], ['html', { open: 'never' }]] : [['list']],
  use: {
    baseURL: process.env['E2E_BASE_URL'] ?? 'http://localhost:4200',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});
