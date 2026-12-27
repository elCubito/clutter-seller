import { afterEach, expect, it, vi } from 'vitest';
import { Api } from '../src/api';

const api = new Api({ address: 'http://nas:8088', username: 'clutter', password: 'zażółć' });

function respond(...responses: (Response | Error)[]) {
  const fetchMock = vi.fn(async (_url: string, _init: RequestInit) => {
    const next = responses.shift()!;
    if (next instanceof Error) {
      throw next;
    }
    return next;
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

afterEach(() => vi.unstubAllGlobals());

it('sends credentials in UTF-8 and the header that protects from CSRF', async () => {
  const fetchMock = respond(Response.json([]));

  await api.items();

  const [url, init] = fetchMock.mock.calls[0]!;
  expect(url).toBe('http://nas:8088/api/export/items');
  expect(init).toMatchObject({
    credentials: 'omit',
    headers: {
      Authorization: `Basic ${Buffer.from('clutter:zażółć').toString('base64')}`,
      'X-Requested-With': 'clutter-seller',
    },
  });
});

it('downloads photos in order', async () => {
  const big = new Uint8Array(100_000).fill(7);
  const photos = [1, 2].map((n) => ({ fileName: `photo-${n}.jpg`, url: `/photos/${n}` }));
  respond(Response.json({ title: 'Kurtka', photos }), new Response(big), new Response('b'));

  const data = await api.transferData('1', 'OLX');

  expect(data.title).toBe('Kurtka');
  expect(data.photos.map((photo) => photo.fileName)).toEqual(['photo-1.jpg', 'photo-2.jpg']);
  expect(Buffer.from(data.photos[0]!.base64, 'base64').equals(Buffer.from(big))).toBe(true);
  expect(atob(data.photos[1]!.base64)).toBe('b');
});

it.each([
  [new TypeError('Failed to fetch'), 'Brak połączenia z http://nas:8088'],
  [new Response('', { status: 401 }), 'Zła nazwa użytkownika lub hasło'],
  [Response.json({ reason: 'DUPLICATE_URL' }, { status: 409 }), 'już przypisany'],
  [Response.json({}, { status: 409 }), 'nie czeka już'],
  [new Response('<html>', { status: 500 }), 'Serwer zgłosił błąd (500)'],
])('explains failure %#', async (response, message) => {
  respond(response);

  await expect(api.publish('1', 'OLX', 'https://www.olx.pl/1')).rejects.toThrow(message);
});
