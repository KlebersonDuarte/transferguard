import { expect, Page, test } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';

const PASSWORD = /^DEMO_PASSWORD=(.*)$/m.exec(readFileSync('../.env', 'utf8'))?.[1].trim() ?? '';

async function signIn(page: Page, user: string): Promise<void> {
  await page.goto('/');
  await page.locator('#username').fill(user);
  await page.locator('#password').fill(PASSWORD);
  await page.locator('#kc-login').click();
}

async function sendMoney(page: Page, destination: string, amount: string): Promise<void> {
  await page.getByLabel('To account').fill(destination);
  await page.getByLabel('Amount in reais').fill(amount);
  await page.getByRole('button', { name: 'Send money' }).click();
}

function publishGarbage(key: string): void {
  execFileSync(
    'docker',
    [
      ...['compose', 'exec', '-T', 'kafka', '/opt/kafka/bin/kafka-console-producer.sh'],
      ...['--bootstrap-server', 'kafka:9092', '--topic', 'risk.events'],
      ...['--reader-property', 'parse.key=true', '--reader-property', 'key.separator=|'],
    ],
    { cwd: '..', input: `${key}|garbage\n` },
  );
}

let browserProblems: string[];

test.beforeEach(({ page }) => {
  browserProblems = [];
  page.on('pageerror', (error) => browserProblems.push(error.message));
  page.on('console', (message) => {
    if (message.type() === 'error') {
      browserProblems.push(message.text());
    }
  });
});

test.afterEach(() => {
  expect(browserProblems).toEqual([]);
});

test('customer follows a transfer to the destination without reloading', async ({ page }) => {
  await signIn(page, 'bruno');
  await sendMoney(page, '100003', '1.00');
  let reloads = 0;
  page.on('load', () => reloads++);

  await expect(page.getByRole('heading', { level: 1 })).toHaveText('R$1.00 arrived');
  await expect(page.getByRole('listitem')).toContainText([
    'Request accepted',
    'Money put on hold',
    'Approved by the risk rules',
    'Money delivered',
  ]);
  expect(reloads).toBe(0);

  await page.getByRole('link', { name: 'Send another transfer' }).click();
  await expect(page.getByRole('row').nth(1)).toContainText('Completed');
  await page.getByRole('link', { name: 'See statement' }).click();
  await expect(page.getByRole('row').nth(1)).toContainText('-R$1.00');
});

test('customer learns why the money came back', async ({ page }) => {
  await signIn(page, 'diego');
  await sendMoney(page, '100002', '5000.01');

  await expect(page.getByRole('heading', { level: 1 })).toHaveText('R$5,000.01 was declined');
  await expect(page.getByText('above the limit for one transfer')).toBeVisible();
});

test('a request repeated after a lost answer sends the money once', async ({ page }) => {
  const statuses: number[] = [];
  await page.route('**/api/v1/transfers', async (route) => {
    if (route.request().method() !== 'POST') {
      return route.continue();
    }
    const response = await route.fetch();
    statuses.push(response.status());
    return statuses.length === 1 ? route.abort() : route.fulfill({ response });
  });
  await signIn(page, 'bruno');
  await sendMoney(page, '100003', '2.00');
  await expect(page.getByText('the money leaves only once')).toBeVisible();

  await page.getByRole('button', { name: 'Send money' }).click();

  await expect(page.getByRole('heading', { level: 1 })).toHaveText('R$2.00 arrived');
  expect(statuses).toEqual([202, 200]);
  browserProblems = browserProblems.filter((problem) => !problem.includes('ERR_FAILED'));
});

test('each role stays on its own pages', async ({ page }) => {
  await signIn(page, 'olivia');
  await expect(page).toHaveURL(/operations$/);
  await page.goto('/statement/100001');
  await expect(page).toHaveURL(/operations$/);

  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page.locator('#username')).toBeVisible();
  await signIn(page, 'ana');
  await expect(page.getByText('available in account 100001')).toBeVisible();
  await page.goto('/operations');
  await expect(page.getByText('available in account 100001')).toBeVisible();
});

test('tokens stay out of the browser storage', async ({ page }) => {
  await signIn(page, 'ana');
  await expect(page.getByText('available in account 100001')).toBeVisible();

  const stored = await page.evaluate(() =>
    JSON.stringify([{ ...localStorage }, { ...sessionStorage }]),
  );

  expect(stored).not.toContain('eyJ');
});

test('operator replays a failed message', async ({ page }) => {
  const key = randomUUID();
  publishGarbage(key);

  await signIn(page, 'olivia');
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Operations');
  const message = page.getByRole('row').filter({ hasText: key });
  await expect(async () => {
    await page.reload();
    await expect(message).toBeVisible({ timeout: 2_000 });
  }).toPass();
  await message.getByRole('button', { name: 'Replay' }).click();

  await expect(page.getByText('Message replayed.')).toBeVisible();
  await expect(message).toHaveCount(0);
  await page.getByRole('button', { name: 'Replayed' }).click();
  await expect(message).toContainText('By olivia');
});

test('every page fits a small phone', async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 740 });
  const overflow = () =>
    page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );

  await page.goto('/');
  await expect(page.locator('#username')).toBeVisible();
  expect(await overflow()).toBe(0);

  await signIn(page, 'ana');
  await expect(page.getByText('available in account 100001')).toBeVisible();
  expect(await overflow()).toBe(0);
  await page.getByRole('link', { name: 'See statement' }).click();
  await expect(page.getByRole('row').nth(1)).toBeVisible();
  expect(await overflow()).toBe(0);

  await page.getByRole('button', { name: 'Sign out' }).click();
  await signIn(page, 'olivia');
  await expect(page.getByRole('heading', { name: 'Failed messages' })).toBeVisible();
  expect(await overflow()).toBe(0);
});
