import { PHOTO_SIZE } from './backend';
import { expect, LAN_ADDRESS, test } from './extension';

test('connects to the backend, sends the item to the form and records the listing', async ({
  context,
  popup,
  backend,
  address,
}) => {
  const site = await context.newPage();
  await site.goto('https://www.olx.pl/form');

  const page = await popup.open(site);
  await popup.configure(address);
  await expect(page.getByLabel('Przedmiot')).toHaveText('Kurtka <b>zimowa</b> (70 zł)');
  await expect(page.getByLabel('OLX', { exact: true })).toBeChecked();
  await page.getByRole('button', { name: 'Przenieś dane' }).click();
  await expect(page.getByRole('status')).toContainText('Przeniesiono');

  // Read from the state of the page, which has to notice the changes like it notices typing.
  await expect
    .poll(() => site.evaluate('state'))
    .toEqual({
      title: 'Kurtka <b>zimowa</b>',
      description: 'Ciepła kurtka.\nMała plamka <script>alert(1)</script>',
      price: '70,50',
      photos: [
        ['photo-1.jpg', 'image/jpeg', PHOTO_SIZE],
        ['photo-2.jpg', 'image/jpeg', PHOTO_SIZE],
      ],
    });
  await expect(site.getByLabel('Tytuł ogłoszenia')).toHaveValue('Kurtka <b>zimowa</b>');
  await expect(site.getByLabel('Dobry')).toBeChecked();
  await expect(site.getByLabel('Cena wysyłki')).toHaveValue('');

  // The fields that depend on the category are filled in with the next transfer.
  const report = (label: string) => popup.page.getByRole('listitem').filter({ hasText: label });
  await expect(report('Kategoria')).toContainText('✎ Kategoria: Moda > Kurtki');
  await expect(report('Marka')).toContainText('✎ Marka: Zara');
  await site.getByLabel('Kategoria').selectOption('Kurtki');
  await site.getByLabel('Tytuł ogłoszenia').fill('Poprawiony tytuł');
  await popup.open(site);
  await expect(report('Marka')).toContainText('✎ Marka: Zara');
  await popup.page.getByRole('button', { name: 'Przenieś dane' }).click();
  await expect(report('Marka')).toContainText('✓ Marka');
  await expect(site.getByLabel('Rozmiar')).toHaveValue('7');
  // The page replaces the fields when the category changes.
  await site.getByLabel('Kategoria').selectOption('Płaszcze');
  await expect(site.getByLabel('Marka')).toHaveValue('');
  await popup.page.getByRole('button', { name: 'Przenieś dane' }).click();
  await expect(site.getByLabel('Marka')).toHaveValue('Zara');
  expect(await site.evaluate('state')).toMatchObject({
    title: 'Poprawiony tytuł',
    brand: 'Zara',
    photos: { length: 2 },
  });
  expect(await site.evaluate('state.submitted')).toBeUndefined();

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
  await popup.open(site);
  await popup.configure(address);
  await expect(popup.page.getByLabel('Przedmiot')).toBeVisible();
  for (const url of [
    'https://example.com/form',
    'https://www.vinted.pl/form',
    'https://www.olx.pl/',
  ]) {
    await site.goto(url);
    const page = await popup.open(site);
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

test('is not stopped by the protection of private network addresses', async ({
  context,
  popup,
  backend,
}) => {
  test.skip(!LAN_ADDRESS, 'This computer is not in a local network');
  const page = await popup.open(await context.newPage());

  await popup.configure(`http://${LAN_ADDRESS}:${await backend.start(LAN_ADDRESS)}`);

  await expect(page.getByLabel('Przedmiot')).toBeVisible();
});

test('passes many large photos to the page', async ({ context, popup, backend, address }) => {
  backend.photoCount = 20;
  backend.photo = Buffer.alloc(1_500_000, 7);
  const site = await context.newPage();
  await site.goto('https://www.olx.pl/form');
  const page = await popup.open(site);
  await popup.configure(address);

  await page.getByRole('button', { name: 'Przenieś dane' }).click();

  await expect(page.getByRole('status')).toContainText('Przeniesiono', { timeout: 20_000 });
  await expect
    .poll(() => site.evaluate('state.photos.map(([, , size]) => size)'))
    .toEqual(Array(20).fill(1_500_000));
});

test('lets the settings be corrected while the server does not answer', async ({
  context,
  popup,
  backend,
  address,
}) => {
  const site = await context.newPage();
  const page = await popup.open(site);
  await popup.configure(address);
  await expect(page.getByLabel('Przedmiot')).toBeVisible();

  let release = () => {};
  backend.hold = new Promise((resolve) => (release = resolve));
  await popup.open(site);
  await expect(popup.page.getByRole('status')).toHaveText('Łączę…');
  await popup.page.getByRole('button', { name: 'Ustawienia' }).click();
  await expect(popup.page.getByLabel('Adres aplikacji')).toHaveValue(address);

  // The late answer does not close the settings.
  const answered = popup.page.waitForResponse(/export/);
  release();
  await answered;
  await popup.page.waitForTimeout(200);
  await expect(popup.page.getByLabel('Adres aplikacji')).toBeVisible();
});

test('locks the choice while data is being transferred', async ({
  context,
  popup,
  backend,
  address,
}) => {
  const site = await context.newPage();
  await site.goto('https://www.olx.pl/form');
  const page = await popup.open(site);
  await popup.configure(address);
  const button = page.getByRole('button', { name: 'Przenieś dane' });
  await expect(button).toBeEnabled();

  let release = () => {};
  backend.hold = new Promise((resolve) => (release = resolve));
  await button.click();
  await expect(page.getByRole('status')).toHaveText('Pobieram zdjęcia…');
  await expect(page.getByLabel('Przedmiot')).toBeDisabled();
  await expect(page.getByLabel('Vinted')).toBeDisabled();
  await expect(button).toBeDisabled();
  release();

  await expect(page.getByRole('status')).toContainText('Przeniesiono');
  await expect(page.getByLabel('Vinted')).toBeEnabled();
});

test('leaves custom dropdowns to the user', async ({ context, popup, address }) => {
  const site = await context.newPage();
  await site.goto('https://www.vinted.pl/form');
  const page = await popup.open(site);
  await popup.configure(address);
  await page.getByRole('button', { name: 'Przenieś dane' }).click();

  await expect(page.getByRole('listitem').filter({ hasText: 'Stan' })).toContainText(
    '✎ Stan: Dobry',
  );
  await expect(page.getByRole('button', { name: 'Kopiuj: Stan' })).toBeVisible();
  await expect(site.getByLabel('Stan')).toHaveValue('');
  await expect(site.getByLabel('Tytuł')).toHaveValue('Kurtka <b>zimowa</b>');
});

test('keeps saying that some photos did not fit', async ({ context, popup, address }) => {
  const site = await context.newPage();
  await site.goto('https://www.olx.pl/form');
  await site.evaluate(() => document.querySelector('#files')!.removeAttribute('multiple'));
  const page = await popup.open(site);
  await popup.configure(address);
  const photos = page.getByRole('listitem').filter({ hasText: 'Zdjęcia' });

  for (let transfer = 0; transfer < 2; transfer++) {
    await page.getByRole('button', { name: 'Przenieś dane' }).click();
    await expect(page.getByRole('status')).toContainText('Przeniesiono');
    await expect(photos).toContainText('Dodano 1 z 2.');
  }
  expect(await site.evaluate('state.photos.length')).toBe(1);
});
