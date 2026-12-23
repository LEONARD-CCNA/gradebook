const { test, expect } = require('@playwright/test');

const shot = (page, name) => page.screenshot({ path: `shots/${name}.png`, fullPage: true });

test.beforeEach(async ({ page }) => {
  await page.goto('/');
  await page.getByLabel('User name').fill('teacher');
  await page.getByLabel('Password').fill('demo-password');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.getByRole('link', { name: 'Form 2 East' }).click();
});

test('the last mark goes in and the results settle', async ({ page }) => {
  const james = page.getByRole('row').filter({ hasText: 'James Mutua' });
  await expect(james).toContainText('1 to enter');
  await page.getByRole('link', { name: 'Geography' }).click();
  const box = page.getByLabel('James Mutua, Exam');
  await box.fill('710');
  await page.getByRole('button', { name: 'Save marks' }).click();
  await expect(page.getByRole('alert')).toHaveText('Nothing was saved. James Mutua, Exam: 710 is more than 100.');
  await expect(box).toHaveValue('710');
  await box.fill('71');
  await shot(page, 'marks');
  await page.getByRole('button', { name: 'Save marks' }).click();
  await expect(page.getByRole('status')).toHaveText('Saved.');
  await page.getByRole('link', { name: 'Results' }).click();
  await expect(james).not.toContainText('to enter');
  await shot(page, 'results');

  await page.getByRole('link', { name: 'James Mutua' }).click();
  await page.getByLabel('Comment for the report card').fill('Good progress in Geography.');
  await page.getByRole('button', { name: 'Save comment' }).click();
  await expect(page.getByRole('status')).toHaveText('Saved.');
  await shot(page, 'student');
  const card = await page.request.get(await page.getByRole('link', { name: 'Report card (PDF)' }).getAttribute('href'));
  expect(card.headers()['content-type']).toBe('application/pdf');
});

test('a subject and a test can be added and removed', async ({ page }) => {
  await page.getByRole('link', { name: 'Set up' }).click();
  await page.getByLabel('New subject').fill('Music');
  await page.getByRole('button', { name: 'Add subject' }).click();
  const music = page.locator('.box').filter({ has: page.getByRole('heading', { name: 'Music' }) });
  await music.getByRole('textbox', { name: 'Test' }).fill('Recital');
  await music.getByRole('button', { name: 'Add a test to Music' }).click();
  await expect(music).toContainText('Recital, out of 100, weight 100');
  await shot(page, 'setup');
  await music.locator('summary').last().click();
  await music.getByRole('button', { name: 'Remove Music', exact: true }).click();
  await expect(music).toHaveCount(0);
});

test('pages fit a phone', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  for (const url of ['/', '/classes/1', '/classes/1/setup', '/classes/1/subjects/1', '/classes/1/students/1']) {
    await page.goto(url);
    expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth), url).toBeLessThanOrEqual(0);
  }
});
