import type { Marketplace } from './marketplaces';
import type { ExportItem, ExportPayload, PhotoFile, TransferData } from './payload';
import type { Settings } from './settings';

/** A failure with a message for the user. */
export class ApiError extends Error {}

const REASONS: Record<string, string> = {
  INVALID_URL: 'To nie jest link do ogłoszenia w tym serwisie.',
  DUPLICATE_URL: 'Ten link jest już przypisany do innego ogłoszenia.',
};

/** Without a limit, the browser waits minutes for an address where nothing answers. */
const TIMEOUT_MS = 8_000;
/** A photo is scaled when it is requested, which takes a while on the NAS. */
const PHOTO_TIMEOUT_MS = 60_000;

/**
 * Client of the backend. Runs only in the popup: with a permission for the host, an extension page may call a
 * plain HTTP server in the home network and needs no CORS headers, unlike a script in an HTTPS page.
 */
export class Api {
  constructor(private readonly settings: Settings) {}

  async items(): Promise<ExportItem[]> {
    return (await this.request('/api/export/items')).json();
  }

  /** Downloads everything the form needs, photos included. */
  async transferData(itemId: string, marketplace: Marketplace): Promise<TransferData> {
    const response = await this.request(`/api/export/items/${itemId}?target=${marketplace}`);
    const payload: ExportPayload = await response.json();
    const photos: PhotoFile[] = [];
    // One by one: the server scales them anyway one at a time.
    for (const { fileName, url } of payload.photos) {
      const photo = await this.request(url, {}, PHOTO_TIMEOUT_MS);
      photos.push({ fileName, base64: toBase64(new Uint8Array(await photo.arrayBuffer())) });
    }
    return { ...payload, photos };
  }

  async publish(itemId: string, marketplace: Marketplace, url: string): Promise<void> {
    await this.request(`/api/items/${itemId}/listings/${marketplace}/publication`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ url }),
    });
  }

  private async request(
    path: string,
    init: RequestInit = {},
    timeout = TIMEOUT_MS,
  ): Promise<Response> {
    const { address, username, password } = this.settings;
    let response: Response;
    try {
      response = await fetch(address + path, {
        ...init,
        // Keeps the browser from showing its own login window or using a login remembered elsewhere.
        credentials: 'omit',
        redirect: 'error',
        signal: AbortSignal.timeout(timeout),
        headers: {
          ...init.headers,
          Authorization: `Basic ${toBase64(new TextEncoder().encode(`${username}:${password}`))}`,
          'X-Requested-With': 'clutter-seller',
        },
      });
    } catch {
      throw new ApiError(
        `Brak połączenia z ${address}. Sprawdź adres w ustawieniach i czy jesteś w sieci domowej.`,
      );
    }
    if (!response.ok) {
      throw new ApiError(await describe(response));
    }
    return response;
  }
}

async function describe(response: Response): Promise<string> {
  if (response.status === 401) {
    return 'Zła nazwa użytkownika lub hasło. Popraw je w ustawieniach.';
  }
  const problem: unknown = await response.json().catch(() => null);
  const reason =
    problem && typeof problem === 'object' && 'reason' in problem ? String(problem.reason) : '';
  if (REASONS[reason]) {
    return REASONS[reason];
  }
  return response.status === 409
    ? 'Ten przedmiot nie czeka już na wystawienie w tym serwisie. Odśwież listę.'
    : `Serwer zgłosił błąd (${response.status}).`;
}

function toBase64(bytes: Uint8Array): string {
  let binary = '';
  // In parts, because the number of arguments of a call is limited.
  for (let i = 0; i < bytes.length; i += 0x8000) {
    binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  }
  return btoa(binary);
}
