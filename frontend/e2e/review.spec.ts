import { expect, test } from '@playwright/test';
import { expectAccessible } from './accessibility';
import { addItem } from './items';

test('reviews a draft, approves it and records where it was listed', async ({ page }, testInfo) => {
  const title = `Kurtka ${testInfo.project.name} ${Date.now()}`;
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
  // Changed one's mind about the other marketplace and back.
  await page.getByRole('button', { name: 'Jednak wystaw na Vinted' }).click();
  await expect(page.getByLabel('Link do ogłoszenia na Vinted')).toBeVisible();
  await expectAccessible(page);
  await page.getByRole('button', { name: 'Nie wystawiam na Vinted' }).click();
  await expect(page.getByLabel('Link do ogłoszenia na Vinted')).toHaveCount(0);

  // Published and recorded without a further click.
  await expect(page.getByRole('link', { name: 'Otwórz na OLX' })).toHaveAttribute(
    'href',
    /^https:\/\/www\.olx\.pl\//,
  );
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
