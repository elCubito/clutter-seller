import { Api, ApiError } from '../api';
import type {} from '../content/content';
import type { FieldReport, TransferResult } from '../content/report';
import { MARKETPLACE_LABELS, marketplaceOf, type Marketplace } from '../marketplaces';
import type { ExportItem, TransferData } from '../payload';
import {
  loadSettings,
  normalizeAddress,
  permissionPattern,
  saveSettings,
  type Settings,
} from '../settings';

const SELECTED_ITEM = 'selectedItem';
const LAST_TRANSFER = 'lastTransfer';

interface Transfer {
  itemId: string;
  marketplace: Marketplace;
  fields: FieldReport[];
}

function element<T extends HTMLElement>(id: string): T {
  const found = document.getElementById(id);
  if (!found) {
    throw new Error(`Missing #${id}`);
  }
  return found as T;
}

const message = element('message');
const main = element('main');
const settingsForm = element<HTMLFormElement>('settings');
const itemSelect = element<HTMLSelectElement>('item');
const transferButton = element<HTMLButtonElement>('transfer');
const openSettingsButton = element<HTMLButtonElement>('open-settings');
const report = element('report');
const publicationForm = element<HTMLFormElement>('publication');
const radios = Array.from(document.querySelectorAll<HTMLInputElement>('input[name=marketplace]'));

let api: Api | null = null;
let items: ExportItem[] = [];
/** Kept until Chrome is closed, because the popup disappears as soon as the user clicks on the page. */
let lastTransfer: Transfer | null = null;

const field = (form: HTMLFormElement, name: string) =>
  form.elements.namedItem(name) as HTMLInputElement;

function show(text: string, isError = false): void {
  message.textContent = text;
  message.hidden = !text;
  message.classList.toggle('error', isError);
}

/** The action in progress. A new one may start only when there is none or the current one can be abandoned. */
let current: { abandonable: boolean } | null = null;

/**
 * Runs what the user has just asked for, with everything locked and failures shown.
 *
 * @param action gets a function that tells whether it was abandoned and should leave the popup alone
 */
async function perform(
  action: (abandoned: () => boolean) => Promise<void>,
  abandonable = false,
): Promise<void> {
  if (current && !current.abandonable) {
    return;
  }
  const mine = { abandonable };
  const abandoned = () => current !== mine;
  current = mine;
  show('');
  updateChoices();
  try {
    await action(abandoned);
  } catch (error) {
    if (!(error instanceof ApiError)) {
      console.error(error);
    }
    if (!abandoned()) {
      show(
        error instanceof ApiError ? error.message : 'Coś poszło nie tak. Spróbuj ponownie.',
        true,
      );
    }
  } finally {
    if (!abandoned()) {
      current = null;
      updateChoices();
    }
  }
}

/** The address is available because opening the popup grants access to the active tab. */
async function activeTab(): Promise<chrome.tabs.Tab | undefined> {
  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  return tab;
}

const selectedItem = () => items.find((item) => item.id === itemSelect.value);
const selectedMarketplace = () =>
  (radios.find((radio) => radio.checked)?.value ?? null) as Marketplace | null;

/** Leaves only the marketplaces where the selected item still waits, and nothing while an action is running. */
function updateChoices(): void {
  const pending = selectedItem()?.pending ?? [];
  const busy = current !== null;
  for (const radio of radios) {
    radio.disabled = !pending.includes(radio.value as Marketplace);
    radio.checked &&= !radio.disabled;
  }
  if (!selectedMarketplace() && pending.length === 1) {
    radios.find((radio) => radio.value === pending[0])!.checked = true;
  }
  const ready = !busy && selectedMarketplace() !== null;
  radios.forEach((radio) => (radio.disabled ||= busy));
  itemSelect.disabled = busy;
  settingsForm.querySelector('button')!.disabled = busy;
  openSettingsButton.disabled = busy && !current?.abandonable;
  showReport();
  transferButton.disabled = !ready;
  publicationForm.querySelector('button')!.disabled = !ready;
}

/** Lists what is left to be entered by hand first. */
function showReport(): void {
  const matches =
    lastTransfer?.itemId === selectedItem()?.id &&
    lastTransfer?.marketplace === selectedMarketplace();
  const fields = matches ? (lastTransfer?.fields ?? []) : [];
  report.hidden = fields.length === 0;
  report.replaceChildren(
    ...fields.filter(({ status }) => status === 'manual').map(reportRow),
    ...fields.filter(({ status }) => status === 'filled').map(reportRow),
  );
}

function reportRow({ label, value, status, note }: FieldReport): HTMLElement {
  const row = document.createElement('li');
  const text = document.createElement('span');
  const name = document.createElement('strong');
  name.textContent = `${status === 'filled' ? '✓' : '✎'} ${label}`;
  text.append(name);
  if (status === 'manual' && value) {
    text.append(`: ${value}`);
    const copy = document.createElement('button');
    copy.type = 'button';
    copy.textContent = 'Kopiuj';
    copy.setAttribute('aria-label', `Kopiuj: ${label}`);
    copy.addEventListener('click', () => {
      void navigator.clipboard.writeText(value).then(() => (copy.textContent = 'Skopiowano'));
    });
    row.append(text, copy);
  } else {
    row.append(text);
  }
  if (note) {
    const hint = document.createElement('small');
    hint.textContent = note;
    text.append(document.createElement('br'), hint);
  }
  return row;
}

async function openSettings(settings: Settings | null): Promise<void> {
  field(settingsForm, 'address').value = settings?.address ?? '';
  field(settingsForm, 'username').value = settings?.username ?? 'clutter';
  field(settingsForm, 'password').value = settings?.password ?? '';
  settingsForm.hidden = false;
  main.hidden = true;
}

async function loadItems(abandoned: () => boolean): Promise<void> {
  const loaded = await api!.items();
  if (abandoned()) {
    return;
  }
  items = loaded;
  lastTransfer =
    ((await chrome.storage.session.get(LAST_TRANSFER))[LAST_TRANSFER] as Transfer | undefined) ??
    null;
  const remembered = (await chrome.storage.local.get(SELECTED_ITEM))[SELECTED_ITEM];
  itemSelect.replaceChildren(
    ...items.map((item) => {
      const option = document.createElement('option');
      option.value = item.id;
      option.textContent = `${item.title} (${item.price} zł)`;
      option.selected = item.id === remembered;
      return option;
    }),
  );
  const tab = await activeTab();
  const marketplace = marketplaceOf(tab?.url);
  for (const radio of radios) {
    radio.checked = radio.value === marketplace;
  }
  field(publicationForm, 'url').value = marketplace ? (tab?.url ?? '') : '';
  settingsForm.hidden = true;
  main.hidden = items.length === 0;
  updateChoices();
  if (items.length === 0) {
    show('Nic nie czeka na wystawienie. Najpierw zatwierdź przedmiot w aplikacji.');
  }
}

async function start(abandoned: () => boolean): Promise<void> {
  const settings = await loadSettings();
  if (
    !settings ||
    !(await chrome.permissions.contains({ origins: [permissionPattern(settings.address)] }))
  ) {
    await openSettings(settings);
    return;
  }
  api = new Api(settings);
  show('Łączę…');
  await loadItems(abandoned);
  if (!abandoned() && items.length > 0) {
    show('');
  }
}

/** Gives back access to addresses used before, so that only the current one stays allowed. */
async function forgetOtherAddresses(address: string): Promise<void> {
  const { origins = [] } = await chrome.permissions.getAll();
  const unused = origins.filter((origin) => origin !== permissionPattern(address));
  if (unused.length > 0) {
    await chrome.permissions
      .remove({ origins: unused })
      .catch((error: unknown) => console.warn('Old permissions were not removed', error));
  }
}

/** Starts the script in the page; nothing runs there before the user clicks. */
async function runInPage(tabId: number, data: TransferData): Promise<TransferResult> {
  await chrome.scripting.executeScript({ target: { tabId }, files: ['content.js'] });
  const [injection] = await chrome.scripting.executeScript({
    target: { tabId },
    func: (transferData: TransferData) => globalThis.clutterSeller!.transfer(transferData),
    args: [data],
  });
  return injection!.result as TransferResult;
}

async function transfer(): Promise<void> {
  const item = selectedItem();
  const marketplace = selectedMarketplace();
  const tab = await activeTab();
  if (!item || !marketplace) {
    return;
  }
  const label = MARKETPLACE_LABELS[marketplace];
  const notAForm = `Otwórz na tej karcie formularz dodawania ogłoszenia na ${label} i spróbuj ponownie.`;
  if (tab?.id === undefined || marketplaceOf(tab.url) !== marketplace) {
    throw new ApiError(notAForm);
  }
  show('Pobieram zdjęcia…');
  const data = await api!.transferData(item.id, marketplace);
  const result = await runInPage(tab.id, data);
  if (result.problem === 'OTHER_ITEM') {
    throw new ApiError(
      'Ten formularz zawiera już inny przedmiot. Odśwież stronę formularza i spróbuj ponownie.',
    );
  }
  if (result.problem) {
    throw new ApiError(notAForm);
  }
  lastTransfer = { itemId: item.id, marketplace, fields: result.fields };
  await chrome.storage.session.set({ [LAST_TRANSFER]: lastTransfer });
  const manual = result.fields.filter(({ status }) => status === 'manual').length;
  show(
    manual > 0
      ? `Przeniesiono. Do uzupełnienia ręcznie: ${manual}.`
      : 'Przeniesiono. Sprawdź formularz i opublikuj ogłoszenie na stronie.',
  );
}

settingsForm.addEventListener('submit', (event) => {
  event.preventDefault();
  const address = normalizeAddress(field(settingsForm, 'address').value);
  if (!address) {
    show('To nie jest poprawny adres, np. http://192.168.1.50:8088', true);
    return;
  }
  const settings = {
    address,
    username: field(settingsForm, 'username').value.trim(),
    password: field(settingsForm, 'password').value,
  };
  // Before anything asynchronous, because Chrome shows the question only in response to a click. Saving goes on
  // meanwhile, because the question may close the popup.
  const permission = chrome.permissions.request({ origins: [permissionPattern(address)] });
  void perform(async (abandoned) => {
    await saveSettings(settings);
    if (!(await permission)) {
      throw new ApiError('Bez zgody na dostęp do tego adresu rozszerzenie nie pobierze danych.');
    }
    await forgetOtherAddresses(address);
    api = new Api(settings);
    await loadItems(abandoned);
  });
});

openSettingsButton.addEventListener('click', () => {
  void perform(async () => openSettings(await loadSettings()));
});

itemSelect.addEventListener('change', () => {
  void chrome.storage.local.set({ [SELECTED_ITEM]: itemSelect.value });
  updateChoices();
});
radios.forEach((radio) => radio.addEventListener('change', updateChoices));
transferButton.addEventListener('click', () => {
  void chrome.storage.local.set({ [SELECTED_ITEM]: itemSelect.value });
  void perform(transfer);
});

publicationForm.addEventListener('submit', (event) => {
  event.preventDefault();
  const item = selectedItem();
  const marketplace = selectedMarketplace();
  if (!item || !marketplace) {
    return;
  }
  void perform(async (abandoned) => {
    await api!.publish(item.id, marketplace, field(publicationForm, 'url').value.trim());
    await loadItems(abandoned);
    show(`Oznaczono jako wystawione na ${MARKETPLACE_LABELS[marketplace]}.`);
  });
});

void perform(start, true);
