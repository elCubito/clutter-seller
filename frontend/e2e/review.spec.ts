import { expect, test } from '@playwright/test';
import { expectAccessible } from './accessibility';
import { addItem } from './items';

test('reviews a draft, approves it and records where it was listed', async ({ page }, testInfo) => {
  const title = `Kurtka ${testInfo.project.name} ${Date.now()}`;
  const link = `https://www.olx.pl/d/oferta/kurtka-${testInfo.project.name}-${Date.now()}.html`;
  await addItem(page);

  // The suggested price is filled in by itself.
  await expect(page.getByLabel('Cena (zł)')).toHaveValue('70');
  await page.getByLabel('Tytuł').fill('x'.repeat(151));
  await expect(page.getByText('Tytuł jest za długi na OLX')).toBeVisible();
  await page.getByLabel('Tytuł').fill(title);
  await page.getByLabel('Cena (zł)').fill('65.5');
  await page.getByLabel('Stan').selectOption('Bardzo dobry');
  await page.getByRole('button', { name: 'Usuń cechę 2' }).click();
  await page.getByRole('button', { name: '+ Dodaj cechę' }).click();
  await page.getByLabel('Nazwa cechy 3').fill('Materiał');
  await page.getByLabel('Wartość cechy 3').fill('Bawełna');
  await expectAccessible(page);

  await page.getByRole('button', { name: 'Zapisz na później' }).click();
  await expect(page.getByText('Zapisano.')).toBeVisible();
  await page.reload();
  await expect(page.getByLabel('Tytuł')).toHaveValue(title);
  await expect(page.getByLabel('Cena (zł)')).toHaveValue('65.5');

  await page.getByRole('checkbox', { name: 'Vinted' }).uncheck();
  await page.getByRole('button', { name: 'Zatwierdź do wystawienia' }).click();
  await expect(page.getByRole('heading', { name: 'Ogłoszenia' })).toBeVisible();
  await expect(page.getByText('Cena: 65,5')).toBeVisible();
  await expect(page.getByText('Bawełna')).toBeVisible();
  await expect(page.getByText('Granatowy')).toHaveCount(0);
  await expectAccessible(page);

  // Back to editing and forward again.
  await page.getByRole('button', { name: 'Popraw opis lub cenę' }).click();
  await expect(page.getByRole('checkbox', { name: 'Vinted' })).not.toBeChecked();
  await page.getByRole('button', { name: 'Zatwierdź do wystawienia' }).click();

  await page.getByRole('button', { name: 'Wystaw na OLX' }).click();
  await expect(page.getByText('Formularz jest wypełniony.')).toBeVisible();
  await expect(page.getByText('Sprawdź kategorię.')).toBeVisible();
  await expectAccessible(page);

  const linkField = page.getByLabel('Link do ogłoszenia na OLX');
  await linkField.fill('https://example.com/kurtka');
  await page.getByRole('button', { name: 'Oznacz jako wystawione' }).click();
  await expect(page.getByRole('alert')).toContainText('To nie jest link do ogłoszenia');
  await linkField.fill(link);
  await page.getByRole('button', { name: 'Oznacz jako wystawione' }).click();

  await expect(page.getByRole('link', { name: 'Otwórz na OLX' })).toHaveAttribute('href', link);
  await expect(page.locator('app-status-badge')).toHaveText('Wystawione');
  await expectAccessible(page);

  await expect(page.getByLabel('Gdzie')).toHaveValue('OLX');
  await page.getByLabel('Ostateczna kwota').fill('60');
  await page.getByRole('button', { name: 'Zapisz sprzedaż' }).click();
  await expect(page.locator('app-listings-panel')).toContainText(/Sprzedane .* za 60/);
  await expect(page.locator('app-status-badge')).toHaveText('Sprzedane');
  await expect(page.getByRole('button', { name: 'Zapisz sprzedaż' })).toHaveCount(0);
  await expectAccessible(page);
});

test('asks before leaving unsaved changes', async ({ page }) => {
  await addItem(page);
  await page.getByLabel('Tytuł').fill('Zmieniony tytuł');

  page.once('dialog', (dialog) => dialog.dismiss());
  await page.getByRole('link', { name: '+ Nowy' }).click();
  await expect(page.getByLabel('Tytuł')).toHaveValue('Zmieniony tytuł');

  page.once('dialog', (dialog) => dialog.accept());
  await page.getByRole('link', { name: '+ Nowy' }).click();
  await expect(page.getByRole('heading', { name: 'Nowy przedmiot' })).toBeVisible();
});

test('does not overwrite changes made on another device', async ({ page, context }) => {
  await addItem(page);
  const other = await context.newPage();
  await other.goto(page.url());
  await other.getByLabel('Tytuł').fill('Poprawione na telefonie');
  await other.getByRole('button', { name: 'Zapisz na później' }).click();
  await expect(other.getByText('Zapisano.')).toBeVisible();
  // The form can be saved again and again.
  await other.getByLabel('Tytuł').fill('Poprawione dwa razy');
  await other.getByRole('button', { name: 'Zapisz na później' }).click();
  await expect(other.getByText('Zapisano.')).toBeVisible();

  await page.getByLabel('Opis').fill('Stary formularz');
  await page.getByRole('button', { name: 'Zapisz na później' }).click();

  await expect(page.getByRole('alert')).toContainText('zmienił się w międzyczasie');
  await other.reload();
  await expect(other.getByLabel('Tytuł')).toHaveValue('Poprawione dwa razy');
});
