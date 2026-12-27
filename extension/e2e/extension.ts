import { cp, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { networkInterfaces, tmpdir } from 'node:os';
import { join } from 'node:path';
import { type BrowserContext, chromium, type Page, test as base } from '@playwright/test';
import { FakeBackend } from './backend';

/** Address of this computer in the local network, if it is in one. */
export const LAN_ADDRESS = Object.values(networkInterfaces())
  .flatMap((addresses) => addresses ?? [])
  .find(
    ({ family, internal, address }) =>
      family === 'IPv4' && !internal && /^(10|172|192\.168)\./.test(address),
  )?.address;

/** Follows from the "key" in the manifest. */
const EXTENSION_ID = 'adhjhkhekpjjdfpagoafckpbekmhhgib';

interface Fixtures {
  backend: FakeBackend;
  /** Address of the backend: plain HTTP on a host that is not localhost, like the NAS. */
  address: string;
  context: BrowserContext;
  popup: Popup;
}

/**
 * The extension in a real Chromium. The marketplaces are replaced with local pages, and no other name can be
 * resolved, so the tests can never reach the real ones.
 */
export const test = base.extend<Fixtures>({
  backend: async ({}, use) => {
    const backend = new FakeBackend();
    await use(backend);
    backend.stop();
  },
  address: async ({ backend }, use) => {
    await use(`http://nas.test:${await backend.start()}`);
  },
  context: async ({}, use) => {
    const directory = await mkdtemp(join(tmpdir(), 'clutter-extension-'));
    const extension = join(directory, 'extension');
    await cp('dist', extension, { recursive: true });
    // Nobody can click "Allow" in a headless browser, and opening the popup in a tab does not grant activeTab.
    const manifestFile = join(extension, 'manifest.json');
    const manifest = JSON.parse(await readFile(manifestFile, 'utf8'));
    manifest.host_permissions = [
      'http://nas.test/*',
      ...(LAN_ADDRESS ? [`http://${LAN_ADDRESS}/*`] : []),
      'https://www.olx.pl/*',
      'https://www.vinted.pl/*',
      'https://example.com/*',
    ];
    await writeFile(manifestFile, JSON.stringify(manifest));

    const context = await chromium.launchPersistentContext(join(directory, 'profile'), {
      channel: 'chromium',
      args: [
        `--disable-extensions-except=${extension}`,
        `--load-extension=${extension}`,
        '--host-resolver-rules=MAP nas.test 127.0.0.1, MAP * ~NOTFOUND, EXCLUDE 127.0.0.1' +
          (LAN_ADDRESS ? `, EXCLUDE ${LAN_ADDRESS}` : ''),
      ],
    });
    await context.route(/^https:\/\/(www\.olx\.pl|www\.vinted\.pl|example\.com)\//, (route) => {
      const { hostname, pathname } = new URL(route.request().url());
      const name = hostname === 'example.com' ? 'other' : hostname.split('.')[1];
      return pathname === '/form'
        ? route.fulfill({
            path: `e2e/pages/${name}-form.html`,
            contentType: 'text/html; charset=utf-8',
          })
        : route.fulfill({ body: '<h1>Strona</h1>', contentType: 'text/html; charset=utf-8' });
    });
    await use(context);
    await context.close();
    await rm(directory, { recursive: true, force: true, maxRetries: 5 });
  },
  popup: async ({ context }, use) => {
    await use(new Popup(context));
  },
});

export class Popup {
  page!: Page;

  constructor(private readonly context: BrowserContext) {}

  /** Opens the popup as a page of its own, with the given page as the active tab. */
  async open(active: Page): Promise<Page> {
    await this.page?.close();
    this.page = await this.context.newPage();
    // The popup looks for the active tab as soon as it starts, so the other page has to be active before.
    await this.page.goto(`chrome-extension://${EXTENSION_ID}/manifest.json`);
    await active.bringToFront();
    await this.page.goto(`chrome-extension://${EXTENSION_ID}/popup.html`);
    return this.page;
  }

  async configure(address: string, password = 'secret'): Promise<void> {
    await this.page.getByLabel('Adres aplikacji').fill(address);
    await this.page.getByLabel('Hasło').fill(password);
    await this.page.getByRole('button', { name: 'Zapisz i połącz' }).click();
  }
}

export { expect } from '@playwright/test';
