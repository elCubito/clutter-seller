import { expect, Page, test } from '@playwright/test';
import { expectAccessible } from './accessibility';
import { addItem } from './items';

const id = () => `${Date.now()}${Math.floor(Math.random() * 1000)}`;

/** Lists a new item on both marketplaces and opens "My listings" narrowed down to it. */
async function listEverywhere(page: Page, title: string): Promise<void> {
  await addItem(page);
  await page.getByLabel('Tytuł').fill(title);
  // The suggested price comes a moment after the draft, and there is no approval without a price.
  await expect(page.getByLabel('Cena (zł)')).toHaveValue('70');
  await page.getByRole('button', { name: 'Zatwierdź do wystawienia' }).click();
  await page.getByLabel('Link do ogłoszenia na OLX').fill(`https://www.olx.pl/${id()}`);
  await page.getByRole('button', { name: 'Oznacz jako wystawione' }).first().click();
  await expect(page.getByRole('link', { name: 'Otwórz na OLX' })).toBeVisible();
  await page.getByLabel('Link do ogłoszenia na Vinted').fill(`https://www.vinted.pl/${id()}`);
  await page.getByRole('button', { name: 'Oznacz jako wystawione' }).click();
  await expect(page.getByRole('link', { name: 'Otwórz na Vinted' })).toBeVisible();

  await page.getByRole('link', { name: 'Moje ogłoszenia' }).click();
  await page.getByLabel('Szukaj w tytułach').fill(title.toUpperCase());
  await expect(tab(page, 'Aktywne', 2)).toBeVisible();
}

const tab = (page: Page, label: string, count: number) =>
  page.getByRole('button', { name: `${label} (${count})` });
const row = (page: Page, title: string, marketplace: string) =>
  page.getByRole('article', { name: `${title}, ${marketplace}` });

test('sells on one marketplace, closes the other listing and undoes the sale', async ({ page }) => {
  const title = `Kurtka ${id()}`;
  await listEverywhere(page, title);
  await expectAccessible(page);

  const olx = row(page, title, 'OLX');
  await expect(olx).toContainText('70');
  await expect
    .poll(() => olx.locator('img').evaluate((image: HTMLImageElement) => image.naturalWidth))
    .toBeGreaterThan(0);
  await olx.getByRole('button', { name: 'Sprzedane' }).click();
  await olx.getByLabel('Cena sprzedaży').fill('65.5');
  await olx.getByRole('button', { name: 'Zapisz sprzedaż' }).click();

  await tab(page, 'Do zamknięcia', 1).click();
  const vinted = row(page, title, 'Vinted');
  await vinted.getByRole('button', { name: 'Zamknięte na Vinted' }).click();

  await tab(page, 'Zamknięte', 2).click();
  await expect(olx).toContainText('Sprzedane za 65,5');
  await expect(vinted).toContainText('Wycofane');
  await expect(vinted.getByRole('button', { name: 'Wznów' })).toHaveCount(0);
  await expectAccessible(page);

  await olx.getByRole('button', { name: 'Cofnij sprzedaż' }).click();
  await expect(tab(page, 'Zamknięte', 1)).toBeVisible();
  await tab(page, 'Aktywne', 1).click();
  await expect(olx).toBeVisible();
});

test('resumes an expired listing with a new link and corrects a link', async ({ page }) => {
  const title = `Lampa ${id()}`;
  await listEverywhere(page, title);
  const olx = row(page, title, 'OLX');
  await page.getByLabel('Serwis').selectOption('OLX');
  await expect(tab(page, 'Aktywne', 1)).toBeVisible();

  await olx.getByRole('button', { name: 'Zamknij' }).click();
  await olx.getByRole('button', { name: 'Wygasło' }).click();
  await tab(page, 'Zamknięte', 1).click();
  await expect(olx).toContainText('Wygasło');

  const resumed = `https://www.olx.pl/${id()}`;
  await olx.getByRole('button', { name: 'Wznów' }).click();
  await olx.getByLabel('Link do nowego ogłoszenia').fill(resumed);
  await olx.getByRole('button', { name: 'Zapisz wznowienie' }).click();
  await tab(page, 'Aktywne', 1).click();
  const link = olx.getByRole('link', { name: 'Otwórz na OLX' });
  await expect(link).toHaveAttribute('href', resumed);
  await expect(link).toHaveAttribute('rel', 'noopener noreferrer');

  await olx.getByRole('button', { name: 'Edytuj link' }).click();
  await olx.getByLabel('Poprawny link').fill('https://www.vinted.pl/1');
  await olx.getByRole('button', { name: 'Zapisz link' }).click();
  await expect(page.getByRole('alert')).toContainText('To nie jest link do ogłoszenia');
  await olx.getByLabel('Poprawny link').fill(`${resumed}-poprawiony`);
  await olx.getByRole('button', { name: 'Zapisz link' }).click();
  await expect(link).toHaveAttribute('href', `${resumed}-poprawiony`);
});
