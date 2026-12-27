import { expect, test } from './extension';

test('connects to the backend, sends the item to the form and records the listing', async ({
  context,
  popup,
  backend,
  address,
}) => {
  const site = await context.newPage();
  await site.goto('https://www.olx.pl/form');
  const received = site.waitForEvent('console', (message) =>
    message.text().startsWith('Clutter Seller'),
  );

  const page = await popup.open(site);
  await popup.configure(address);
  await expect(page.getByLabel('Przedmiot')).toHaveText('Kurtka <b>zimowa</b> (70 zł)');
  await expect(page.getByLabel('OLX', { exact: true })).toBeChecked();
  await page.getByRole('button', { name: 'Przenieś dane' }).click();
  await expect(page.getByRole('status')).toContainText('Przeniesiono');

  const data = await (await received).args()[1]!.jsonValue();
  expect(data).toMatchObject({ title: 'Kurtka <b>zimowa</b>', price: 70.5 });
  expect(data.photos.map((photo: { base64: string }) => photo.base64.slice(0, 5))).toEqual([
    'iVBOR',
    'iVBOR',
  ]);
  expect(await site.evaluate(() => document.body.dataset['submitted'])).toBeUndefined();

  // After publishing, the user opens the popup on the page of the listing.
  await site.goto('https://www.olx.pl/oferta/1');
  await popup.open(site);
  await expect(popup.page.getByLabel(/link do ogłoszenia/)).toHaveValue(
    'https://www.olx.pl/oferta/1',
  );
  await popup.page.getByRole('button', { name: 'Oznacz jako wystawione' }).click();
  await expect(popup.page.getByRole('status')).toContainText('Oznaczono jako wystawione na OLX');
  expect(backend.published).toEqual([
    { path: '/api/items/1/listings/OLX/publication', url: 'https://www.olx.pl/oferta/1' },
  ]);
  await expect(popup.page.getByLabel('OLX', { exact: true })).toBeDisabled();
  await expect(popup.page.getByLabel('Vinted')).toBeChecked();
  // No preflight: with a permission for the host the server does not need CORS.
  expect(backend.methods).not.toContain('OPTIONS');
});

test('refuses pages that are not the form of the chosen marketplace', async ({
  context,
  popup,
  address,
}) => {
  const site = await context.newPage();
  for (const url of [
    'https://example.com/form',
    'https://www.vinted.pl/form',
    'https://www.olx.pl/',
  ]) {
    await site.goto(url);
    const page = await popup.open(site);
    if (await page.getByLabel('Adres aplikacji').isVisible()) {
      await popup.configure(address);
    }
    await page.getByLabel('OLX', { exact: true }).check();
    await page.getByRole('button', { name: 'Przenieś dane' }).click();
    await expect(page.getByRole('status')).toContainText('Otwórz na tej karcie formularz');
  }
});

test('explains a wrong password and keeps the settings open', async ({
  context,
  popup,
  address,
}) => {
  const page = await popup.open(await context.newPage());

  await popup.configure(address, 'wrong');

  await expect(page.getByRole('status')).toContainText('Zła nazwa użytkownika lub hasło');
  await popup.configure(address);
  await expect(page.getByLabel('Przedmiot')).toBeVisible();
});
