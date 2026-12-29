import { expect, test } from '@playwright/test';
import { seedPassword, signIn } from './support';

test.describe('sign-in and session', () => {
  test('a wrong password gets one neutral message and keeps the e-mail address', async ({ page }) => {
    await signIn(page, 'emma', 'definitely-not-the-password');
    await expect(page.getByRole('alert')).toHaveText('The e-mail address or password is not correct.');
    await expect(page).toHaveURL(/\/login/);
    await expect(page.getByLabel('Password', { exact: true })).toHaveValue('');
    await expect(page.getByLabel('E-mail address')).toHaveValue('emma@demo.example');
  });

  test('a protected page sends guests to sign-in and returns them after signing in', async ({ page }) => {
    await page.goto('/tickets?status=NEW');
    await expect(page).toHaveURL(/\/login\?returnUrl=/);
    await page.getByLabel('E-mail address').fill('emma@demo.example');
    await page.getByLabel('Password', { exact: true }).fill(seedPassword());
    await page.getByRole('button', { name: 'Sign in' }).click();
    await expect(page).toHaveURL(/\/tickets\?status=NEW$/);
  });

  test('a return address that points to another site is ignored', async ({ page }) => {
    await page.goto(`/login?returnUrl=${encodeURIComponent('https://evil.example/phish')}`);
    await page.getByLabel('E-mail address').fill('emma@demo.example');
    await page.getByLabel('Password', { exact: true }).fill(seedPassword());
    await page.getByRole('button', { name: 'Sign in' }).click();
    await expect(page).toHaveURL(/\/dashboard$/);
  });

  test('signing out ends the session', async ({ page }) => {
    await signIn(page, 'emma');
    await expect(page).toHaveURL(/\/dashboard$/);
    await page.getByRole('button', { name: /^Account menu/ }).click();
    await page.getByRole('menuitem', { name: 'Sign out' }).click();
    await expect(page).toHaveURL(/\/login/);
    await page.goto('/tickets');
    await expect(page).toHaveURL(/\/login\?returnUrl=%2Ftickets/);
  });

  test('the dark theme is applied immediately and survives a reload', async ({ page }) => {
    await signIn(page, 'emma');
    await expect(page).toHaveURL(/\/dashboard$/);
    await page.getByRole('button', { name: /^Theme:/ }).click();
    await page.getByRole('menuitem', { name: 'Dark' }).click();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
    await page.reload();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
    await page.getByRole('button', { name: /^Theme:/ }).click();
    await page.getByRole('menuitem', { name: 'Light' }).click();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
  });
});
