import { expect, test } from '@playwright/test';
import { expectAccessible } from './accessibility';

test('publishes the item right after sending the photos', async ({ page }) => {
  await page.goto('/new');
  await page.getByTestId('gallery').setInputFiles('public/icons/icon-512.png');
  await expect(page.getByRole('checkbox', { name: 'OLX' })).toBeChecked();
  await expectAccessible(page);
  await page.getByRole('button', { name: 'Wyślij (1)' }).click();
  await expect(page.getByRole('status')).toContainText('Wysłano');

  await page.getByRole('link', { name: 'Formularze' }).click();
  const olx = page.getByRole('article', { name: /, OLX$/ });
  const vinted = page.getByRole('article', { name: /, Vinted$/ });
  await expect(olx).toContainText('Opublikowany', { timeout: 30_000 });
  await expect(vinted).toContainText('Opublikowany', { timeout: 30_000 });
  await expect(olx).toContainText('Sprawdź kategorię.');
  await expect(olx).toContainText('70');
  await expectAccessible(page);

  // The link was found by Claude only on OLX.
  await expect(olx.getByRole('link', { name: /Otwórz na OLX/ })).toBeVisible();
  await olx.getByRole('button', { name: 'Sprawdzone' }).click();
  await expect(olx).toHaveCount(0);
  await vinted.getByRole('textbox').fill('https://example.com/kurtka');
  await vinted.getByRole('button', { name: 'Oznacz jako wystawione' }).click();
  await expect(page.getByRole('alert')).toContainText('To nie jest link do ogłoszenia');
  await vinted.getByRole('textbox').fill(`https://www.vinted.pl/${Date.now()}`);
  await vinted.getByRole('button', { name: 'Oznacz jako wystawione' }).click();
  await expect(vinted).toHaveCount(0);

  await page.getByRole('link', { name: 'Przedmioty' }).click();
  await expect(page.locator('app-item-list li').first()).toContainText('Wystawione');
});
