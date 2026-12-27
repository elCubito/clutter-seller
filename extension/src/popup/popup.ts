import { Api, ApiError } from '../api';
import type { TransferResult } from '../content/content';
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
const publicationForm = element<HTMLFormElement>('publication');
const radios = Array.from(document.querySelectorAll<HTMLInputElement>('input[name=marketplace]'));

let api: Api | null = null;
let items: ExportItem[] = [];

const field = (form: HTMLFormElement, name: string) =>
  form.elements.namedItem(name) as HTMLInputElement;

function show(text: string, isError = false): void {
  message.textContent = text;
  message.hidden = !text;
  message.classList.toggle('error', isError);
}

/** Runs what the user has just asked for, with the buttons locked and failures shown. */
async function perform(action: () => Promise<void>): Promise<void> {
  const buttons = Array.from(document.querySelectorAll('button'), (button) => ({
    button,
    disabled: button.disabled,
  }));
  buttons.forEach(({ button }) => (button.disabled = true));
  show('');
  try {
    await action();
  } catch (error) {
    if (!(error instanceof ApiError)) {
      console.error(error);
    }
    show(error instanceof ApiError ? error.message : 'Coś poszło nie tak. Spróbuj ponownie.', true);
  } finally {
    buttons.forEach(({ button, disabled }) => (button.disabled = disabled));
    updateChoices();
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

/** Leaves only the marketplaces where the selected item still waits. */
function updateChoices(): void {
  const pending = selectedItem()?.pending ?? [];
  for (const radio of radios) {
    radio.disabled = !pending.includes(radio.value as Marketplace);
    radio.checked &&= !radio.disabled;
  }
  if (!selectedMarketplace() && pending.length === 1) {
    radios.find((radio) => radio.value === pending[0])!.checked = true;
  }
  const ready = selectedMarketplace() !== null;
  transferButton.disabled = !ready;
  publicationForm.querySelector('button')!.disabled = !ready;
}

async function openSettings(settings: Settings | null): Promise<void> {
  field(settingsForm, 'address').value = settings?.address ?? '';
  field(settingsForm, 'username').value = settings?.username ?? 'clutter';
  field(settingsForm, 'password').value = settings?.password ?? '';
  settingsForm.hidden = false;
  main.hidden = true;
}

async function loadItems(): Promise<void> {
  items = await api!.items();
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

async function start(): Promise<void> {
  const settings = await loadSettings();
  if (
    !settings ||
    !(await chrome.permissions.contains({ origins: [permissionPattern(settings.address)] }))
  ) {
    await openSettings(settings);
    return;
  }
  api = new Api(settings);
  await loadItems();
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
  if (!result.recognized) {
    throw new ApiError(notAForm);
  }
  show('Przeniesiono. Sprawdź formularz i opublikuj ogłoszenie na stronie.');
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
  void perform(async () => {
    await saveSettings(settings);
    if (!(await permission)) {
      throw new ApiError('Bez zgody na dostęp do tego adresu rozszerzenie nie pobierze danych.');
    }
    api = new Api(settings);
    await loadItems();
  });
});

element('open-settings').addEventListener('click', () => {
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
  void perform(async () => {
    await api!.publish(item.id, marketplace, field(publicationForm, 'url').value.trim());
    await loadItems();
    show(`Oznaczono jako wystawione na ${MARKETPLACE_LABELS[marketplace]}.`);
  });
});

void perform(start);
