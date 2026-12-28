import { expect, test } from '@playwright/test';
import { expectAccessible } from './accessibility';

const PHOTO_A = 'public/icons/icon-512.png';
const PHOTO_B = 'public/icons/icon-192.png';

test('adds an item from photos, reorders them and deletes the item', async ({ page }, testInfo) => {
  const note = `Kurtka zażółcona ${testInfo.project.name} ${Date.now()}`;

  await page.goto('/new');
  await page.getByTestId('gallery').setInputFiles([PHOTO_A, PHOTO_B]);
  await page.getByLabel('Notatka dla AI').fill(note);
  await page.getByRole('checkbox', { name: 'OLX' }).uncheck();
  await page.getByRole('checkbox', { name: 'Vinted' }).uncheck();
  await expectAccessible(page);
  await page.getByRole('button', { name: 'Wyślij (2)' }).click();
  await expect(page.getByRole('status')).toContainText('Wysłano');

  await page.getByRole('link', { name: 'Przedmioty' }).click();
  // AI replaces the note with a title sooner or later, so the newest item is found by its place.
  const row = page.locator('app-item-list li a').first();
  await expect(row).toContainText('zdjęcia: 2');
  await expectAccessible(page);
  await row.click();

  // Shows up by itself, without a reload.
  await expect(page.getByRole('heading', { name: 'Kurtka zimowa Zara M' })).toBeVisible();
  await expect(page.getByLabel('Opis')).toHaveValue(
    'Ciepła kurtka na zimę.\nMała plamka na rękawie.',
  );
  await expect(page.getByText(`Twoja notatka: ${note}`)).toBeVisible();
  await expect(page.getByText('Sugerowana cena: 70 zł')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Zara kurtka' })).toBeVisible();
  await expectAccessible(page);
  const first = page.locator('app-photo-strip img').first();
  await expect.poll(() => first.evaluate((img: HTMLImageElement) => img.naturalWidth)).toBe(400);
  const secondUrl = await page.locator('app-photo-strip img').nth(1).getAttribute('src');
  await page.getByRole('button', { name: 'Przesuń zdjęcie 2 wcześniej' }).click();
  await expect(first).toHaveAttribute('src', secondUrl!);

  // The address exists only in the browser's router, so a reload depends on the server's fallback.
  await page.reload();
  await expect(first).toHaveAttribute('src', secondUrl!);

  const itemApi = `/api${new URL(page.url()).pathname}`;
  page.on('dialog', (dialog) => dialog.accept());
  await page.getByRole('button', { name: 'Usuń przedmiot' }).click();
  await expect(page.getByRole('heading', { name: 'Przedmioty' })).toBeVisible();
  expect((await page.request.get(itemApi)).status()).toBe(404);
});

test('tells which photo was rejected and keeps the rest', async ({ page }) => {
  await page.goto('/new');
  await page.getByTestId('gallery').setInputFiles([PHOTO_A, 'package.json']);
  await page.getByRole('button', { name: 'Wyślij (2)' }).click();

  await expect(page.getByRole('alert')).toContainText('Zdjęcie nr 2 ma nieobsługiwany format');
  await page.getByRole('button', { name: 'Usuń zdjęcie 2' }).click();
  await page.getByRole('checkbox', { name: 'OLX' }).uncheck();
  await page.getByRole('checkbox', { name: 'Vinted' }).uncheck();
  await page.getByRole('button', { name: 'Wyślij (1)' }).click();
  await expect(page.getByRole('status')).toContainText('Wysłano');
});

test('fits the screen without horizontal scrolling', async ({ page }) => {
  for (const path of ['/new', '/items', '/forms', '/listings']) {
    await page.goto(path);
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );
    expect(overflow, path).toBeLessThanOrEqual(0);
  }
});

test('shows nothing without credentials', async ({ baseURL }) => {
  // Plain fetch, because Playwright's own requests carry the configured credentials.
  const status = async (path: string) => (await fetch(baseURL + path)).status;

  expect(await status('/items')).toBe(401);
  expect(await status('/api/items')).toBe(401);
  expect(await status('/manifest.webmanifest')).toBe(200);
});
