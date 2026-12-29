import { BrowserContext, Page, expect, test } from '@playwright/test';
import { choose, sessionFor } from './support';

/**
 * The central journey of the product, through the real UI and API:
 * an employee reports a problem, an agent takes it, talks to the requester (and privately to colleagues),
 * resolves it, and the employee confirms.
 */
test.describe.serial('ticket lifecycle', () => {
  const title = `E2E badge reader fails ${Date.now()}`;
  let ticketUrl = '';
  let employee: { context: BrowserContext; page: Page };
  let agent: { context: BrowserContext; page: Page };

  test.beforeAll(async ({ browser }) => {
    employee = await sessionFor(browser, 'emma');
    agent = await sessionFor(browser, 'agent');
  });

  test.afterAll(async () => {
    await employee?.context.close();
    await agent?.context.close();
  });

  test('the employee reports a problem and lands on the new ticket', async () => {
    const { page } = employee;
    await page.getByRole('link', { name: 'New ticket' }).first().click();
    await expect(page).toHaveURL(/\/tickets\/new$/);
    await page.getByLabel('Title').fill(title);
    await choose(page, 'Category', 'Hardware');
    await choose(page, 'Impact', 'High');
    await choose(page, 'Urgency', 'Medium');
    await page.getByLabel('Description').fill('Since this morning the reader blinks red and the door stays locked. Colleagues have the same problem.');
    await page.getByLabel('Tags (optional)').fill('door, access');
    await page.getByRole('button', { name: 'Create ticket' }).click();

    await expect(page).toHaveURL(/\/tickets\/[0-9a-f-]{36}$/);
    ticketUrl = page.url();
    await expect(page.getByRole('heading', { name: title, level: 1 })).toBeVisible();
    await expect(page.getByText(/OPS-\d{6}/).first()).toBeVisible();
    await expect(page.locator('.badges').getByText('New', { exact: true })).toBeVisible();
  });

  test('the employee can add a comment, and sees no staff controls', async () => {
    const { page } = employee;
    await page.getByLabel('Write a message').fill('Update: it also fails for visitors.');
    await page.getByRole('button', { name: 'Send message' }).click();
    await expect(page.getByText('Update: it also fails for visitors.')).toBeVisible();
    await expect(page.getByRole('radio', { name: 'Internal note' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Accept ticket' })).toHaveCount(0);
  });

  test('the new ticket is in the employee list, found by search', async () => {
    const { page } = employee;
    await page.goto('/tickets');
    await page.getByPlaceholder('Ticket number, title or description').fill(title);
    await page.getByRole('button', { name: 'Search' }).click();
    await expect(page.locator('tbody tr')).toHaveCount(1);
    await expect(page.locator('tbody tr').first()).toContainText(title);
  });

  test('the agent accepts the ticket and starts work', async () => {
    const { page } = agent;
    await page.goto(ticketUrl);
    await expect(page.getByRole('heading', { name: title, level: 1 })).toBeVisible();
    await page.getByRole('button', { name: 'Accept ticket' }).click();
    await expect(page.locator('.badges').getByText('Triaged', { exact: true })).toBeVisible();
    await page.getByRole('button', { name: 'Start work' }).click();
    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    await dialog.getByRole('button', { name: 'Start work' }).click();
    await expect(dialog).toBeHidden();
    await expect(page.locator('.badges').getByText('In progress', { exact: true })).toBeVisible();
  });

  test('the agent writes an internal note and a public reply', async () => {
    const { page } = agent;
    await page.getByRole('radio', { name: 'Internal note' }).click();
    await page.getByLabel(/Internal note \(the requester cannot see it\)/).fill('Checked the controller: firmware is two versions behind.');
    await page.getByRole('button', { name: 'Add note' }).click();
    await expect(page.getByText('Checked the controller: firmware is two versions behind.')).toBeVisible();

    await page.getByRole('radio', { name: 'Reply to requester' }).click();
    await page.getByLabel('Write a message').fill('We are updating the firmware now. The door will work again in about 20 minutes.');
    await page.getByRole('button', { name: 'Send message' }).click();
    await expect(page.getByText('We are updating the firmware now.')).toBeVisible();
  });

  test('resolving needs a resolution summary', async () => {
    const { page } = agent;
    await page.getByRole('button', { name: 'Resolve ticket' }).click();
    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    await dialog.getByRole('button', { name: 'Resolve ticket' }).click();
    await expect(dialog).toBeVisible(); // still open: the summary is missing
    await expect(dialog.getByText('Describe what fixed the problem.')).toBeVisible();
    await dialog.getByLabel('How was it resolved?').fill('Updated the reader firmware and re-synchronised the access list.');
    await dialog.getByRole('button', { name: 'Resolve ticket' }).click();
    await expect(dialog).toBeHidden();
    await expect(page.locator('.badges').getByText('Resolved', { exact: true })).toBeVisible();
  });

  test('the employee sees the reply and the resolution, but never the internal note', async () => {
    const { page } = employee;
    await page.goto(ticketUrl);
    await expect(page.getByText('We are updating the firmware now.')).toBeVisible();
    await expect(page.getByText('Updated the reader firmware and re-synchronised the access list.')).toBeVisible();
    await expect(page.getByText('firmware is two versions behind')).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Confirm resolution' })).toBeVisible();
  });

  test('the employee confirms and the ticket is closed for good', async () => {
    const { page } = employee;
    await page.getByRole('button', { name: 'Confirm resolution' }).click();
    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    await dialog.getByRole('button', { name: 'Confirm resolution' }).click();
    await expect(dialog).toBeHidden();
    await expect(page.locator('.badges').getByText('Closed', { exact: true })).toBeVisible();
    await expect(page.getByLabel('Write a message')).toHaveCount(0);
  });

  test('every step left an entry in the history, oldest first', async () => {
    const { page } = agent;
    await page.goto(ticketUrl);
    await expect(page.getByRole('heading', { name: title, level: 1 })).toBeVisible();
    await page.getByRole('tab', { name: 'History' }).click();
    const entries = page.locator('ol.timeline > li');
    await expect(entries.first()).toBeVisible();

    const text = (await entries.allInnerTexts()).map((entry) => entry.replace(/\s+/g, ' '));
    const steps = [
      /Ticket created/,
      /Taken by /,
      /Status changed from New to Triaged/,
      /Status changed from Triaged to In progress/,
      /Status changed from In progress to Resolved/,
      /Status changed from Resolved to Closed/,
    ];
    let from = 0;
    for (const step of steps) {
      const at = text.findIndex((entry, index) => index >= from && step.test(entry));
      expect(at, `history entry ${step} (after position ${from}) in:\n${text.join('\n')}`).toBeGreaterThanOrEqual(from);
      from = at + 1;
    }
  });
});
