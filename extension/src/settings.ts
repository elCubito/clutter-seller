export interface Settings {
  /** Origin of the backend, e.g. http://192.168.1.50:8088 */
  address: string;
  username: string;
  password: string;
}

const KEY = 'settings';

/** Reduces what the user typed to an origin; returns null when it is not a web address. */
export function normalizeAddress(input: string): string | null {
  const text = input.trim();
  const url = /^[a-z][a-z\d+.-]*:\/\//i.test(text) ? text : `http://${text}`;
  if (!text || !URL.canParse(url)) {
    return null;
  }
  const { protocol, origin } = new URL(url);
  return protocol === 'http:' || protocol === 'https:' ? origin : null;
}

/** Pattern of the host permission. Without a port, because it covers all ports of the host anyway. */
export function permissionPattern(address: string): string {
  const { protocol, hostname } = new URL(address);
  return `${protocol}//${hostname}/*`;
}

export async function loadSettings(): Promise<Settings | null> {
  const stored = await chrome.storage.local.get(KEY);
  return (stored[KEY] as Settings | undefined) ?? null;
}

export async function saveSettings(settings: Settings): Promise<void> {
  await chrome.storage.local.set({ [KEY]: settings });
}
