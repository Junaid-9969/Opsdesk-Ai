import { APIResponse, expect, test } from '@playwright/test';
import { csrfToken, sessionFor } from './support';

const json = async (response: APIResponse): Promise<any> => response.json(); // eslint-disable-line @typescript-eslint/no-explicit-any

test.describe('who may do what (enforced by the backend, not just hidden in the UI)', () => {
  test('an employee is sent to the "no access" page for administration pages and sees no admin navigation', async ({ browser }) => {
    const { context, page } = await sessionFor(browser, 'emma');
    const nav = page.getByRole('navigation').first();
    for (const hidden of ['Users', 'Audit log', 'SLA policies', 'Settings']) {
      await expect(nav.getByRole('link', { name: hidden })).toHaveCount(0);
    }
    for (const path of ['/admin/users', '/admin/settings', '/audit', '/analytics']) {
      await page.goto(path);
      await expect(page).toHaveURL(/\/forbidden$/);
    }
    await context.close();
  });

  test('the API itself refuses an employee, a guest, and a write without the CSRF token', async ({ browser, playwright, baseURL }) => {
    const { context, page } = await sessionFor(browser, 'emma');
    expect((await page.request.get('/api/v1/admin/users')).status()).toBe(403);
    expect((await page.request.get('/api/v1/audit/events')).status()).toBe(403);
    expect((await page.request.get('/api/v1/analytics/admin')).status()).toBe(403);

    // signed in, but the write carries no X-XSRF-TOKEN header
    const noToken = await page.request.post('/api/v1/tickets', { data: { title: 'No token', description: 'Should not be created.' } });
    expect(noToken.status()).toBe(403);

    const guest = await playwright.request.newContext({ baseURL });
    expect((await guest.get('/api/v1/tickets')).status()).toBe(401);
    expect((await guest.get('/api/v1/admin/users')).status()).toBe(401);
    await guest.dispose();
    await context.close();
  });

  test("one employee cannot read another employee's ticket, not even with the exact address", async ({ browser }) => {
    const eli = await sessionFor(browser, 'eli');
    // a category belongs to one ticket type; "Hardware" is an incident category of the demo data
    const categories: Array<{ id: string; name: string }> = await json(await eli.page.request.get('/api/v1/categories?ticketType=INCIDENT'));
    const category = categories.find((c) => c.name === 'Hardware') ?? categories[0];
    const create = await eli.page.request.post('/api/v1/tickets', {
      headers: { 'X-XSRF-TOKEN': await csrfToken(eli.context), 'Idempotency-Key': crypto.randomUUID() },
      data: {
        title: `Private ticket ${Date.now()}`,
        description: 'This ticket belongs to Eli and nobody else may read it.',
        ticketType: 'INCIDENT',
        categoryId: category.id,
        impact: 'LOW',
        urgency: 'LOW',
        tags: [],
      },
    });
    expect(create.status()).toBe(201);
    const ticketId = (await json(create)).id as string;
    expect((await eli.page.request.get(`/api/v1/tickets/${ticketId}`)).status()).toBe(200);

    const emma = await sessionFor(browser, 'emma');
    expect((await emma.page.request.get(`/api/v1/tickets/${ticketId}`)).status()).toBe(404);
    await emma.page.goto(`/tickets/${ticketId}`);
    await expect(emma.page.getByText('Ticket not found')).toBeVisible();
    const list = await json(await emma.page.request.get('/api/v1/tickets?size=100'));
    expect(JSON.stringify(list)).not.toContain(ticketId);

    await emma.context.close();
    await eli.context.close();
  });

  test('an auditor can read the audit log but not the tickets', async ({ browser }) => {
    const { context, page } = await sessionFor(browser, 'auditor');
    expect((await page.request.get('/api/v1/audit/events')).status()).toBe(200);
    expect((await page.request.get('/api/v1/tickets')).status()).toBe(403);
    await page.goto('/audit');
    await expect(page.getByRole('heading', { name: 'Audit log', level: 1 })).toBeVisible();
    await expect(page.getByRole('button', { name: /Export CSV/ })).toBeVisible();
    await context.close();
  });
});
