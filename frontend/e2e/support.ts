import { Browser, BrowserContext, Page, expect } from '@playwright/test';

/** The demo accounts created by the development seed: <key>@demo.example, all with the same password. */
export type DemoAccount = 'admin' | 'lead' | 'netlead' | 'agent' | 'agent2' | 'netagent' | 'emma' | 'eli' | 'auditor';

export function seedPassword(): string {
  const password = process.env['E2E_SEED_PASSWORD'];
  if (!password) {
    throw new Error('Set E2E_SEED_PASSWORD to the OPSDESK_SEED_PASSWORD the stack was started with.');
  }
  return password;
}

export async function signIn(page: Page, account: DemoAccount | string, password: string = seedPassword()): Promise<void> {
  await page.goto('/login');
  await page.getByLabel('E-mail address').fill(account.includes('@') ? account : `${account}@demo.example`);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
}

/** A fresh browser context (own cookies) already signed in as the given demo account and sitting on the dashboard. */
export async function sessionFor(browser: Browser, account: DemoAccount): Promise<{ context: BrowserContext; page: Page }> {
  const context = await browser.newContext();
  const page = await context.newPage();
  await signIn(page, account);
  await expect(page).toHaveURL(/\/dashboard$/);
  return { context, page };
}

/** Chooses an option of an Angular Material select; without a name the first option is taken. */
export async function choose(page: Page, label: string, option?: string): Promise<void> {
  await page.getByRole('combobox', { name: label }).click();
  const options = page.getByRole('option');
  if (option) {
    await page.getByRole('option', { name: option, exact: true }).click();
  } else {
    await options.first().click();
  }
}

/** Reads the CSRF token the backend put in a cookie, for tests that call the API directly. */
export async function csrfToken(context: BrowserContext): Promise<string> {
  const cookie = (await context.cookies()).find((c) => c.name === 'XSRF-TOKEN');
  if (!cookie) {
    throw new Error('No XSRF-TOKEN cookie; sign in first.');
  }
  return cookie.value;
}
