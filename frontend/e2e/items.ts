import { expect, Page } from '@playwright/test';

/** Adds an item with one photo, opens it and waits for the draft of the fake AI. */
export async function addItem(page: Page): Promise<void> {
  await page.goto('/new');
  await page.getByTestId('gallery').setInputFiles('public/icons/icon-512.png');
  // These tests review the draft themselves.
  await page.getByRole('checkbox', { name: 'OLX' }).uncheck();
  await page.getByRole('checkbox', { name: 'Vinted' }).uncheck();
  await page.getByRole('button', { name: 'Wyślij (1)' }).click();
  await expect(page.getByRole('status')).toContainText('Wysłano');
  await page.getByRole('link', { name: 'Przedmioty' }).click();
  await page.locator('app-item-list li a').first().click();
  await expect(page.getByRole('heading', { name: 'Sprawdź i popraw' })).toBeVisible();
}
