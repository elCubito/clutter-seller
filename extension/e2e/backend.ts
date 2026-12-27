import { createServer, type Server } from 'node:http';
import { readFileSync } from 'node:fs';
import type { AddressInfo } from 'node:net';

const AUTHORIZATION = `Basic ${Buffer.from('clutter:secret').toString('base64')}`;
const PHOTO = readFileSync('public/icons/icon-128.png');
export const PHOTO_SIZE = PHOTO.length;

/** Stands in for the backend. Like the real one, it knows nothing about CORS. */
export class FakeBackend {
  readonly published: { path: string; url: string }[] = [];
  readonly methods: string[] = [];
  photoCount = 2;
  photo = PHOTO;
  /** While set, requests wait for it. */
  hold: Promise<void> | null = null;
  private pending = ['OLX', 'VINTED'];
  private server?: Server;

  async start(host = '127.0.0.1'): Promise<number> {
    const server = createServer(async (request, response) => {
      this.methods.push(request.method!);
      await this.hold;
      const send = (status: number, body: string | Buffer = '', type = 'application/json') =>
        response.writeHead(status, { 'Content-Type': type }).end(body);
      if (request.headers.authorization !== AUTHORIZATION) {
        response.setHeader('WWW-Authenticate', 'Basic realm="Realm"');
        return send(401);
      }
      const { pathname, searchParams } = new URL(request.url!, 'http://backend');
      if (request.method === 'POST' && request.headers['x-requested-with']) {
        const chunks: Buffer[] = [];
        for await (const chunk of request) {
          chunks.push(chunk);
        }
        const { url } = JSON.parse(Buffer.concat(chunks).toString());
        this.published.push({ path: pathname, url });
        this.pending = this.pending.filter((marketplace) => !pathname.includes(marketplace));
        return send(204);
      }
      if (pathname === '/api/export/items') {
        const items = this.pending.length
          ? [{ id: '1', title: 'Kurtka <b>zimowa</b>', price: 70, pending: this.pending }]
          : [];
        return send(200, JSON.stringify(items));
      }
      if (pathname === '/api/export/items/1') {
        return send(200, JSON.stringify(payload(searchParams.get('target')!, this.photoCount)));
      }
      if (pathname.startsWith('/api/export/items/1/photos/')) {
        return send(200, this.photo, 'image/png');
      }
      return send(404);
    });
    this.server = server;
    await new Promise<void>((resolve) => server.listen(0, host, resolve));
    return (server.address() as AddressInfo).port;
  }

  stop(): void {
    this.server?.closeAllConnections();
    this.server?.close();
  }
}

const payload = (marketplace: string, photoCount: number) => ({
  itemId: '1',
  marketplace,
  title: 'Kurtka <b>zimowa</b>',
  description: 'Ciepła kurtka.\nMała plamka <script>alert(1)</script>',
  price: 70.5,
  condition: 'Dobry',
  packageSize: 'Mała',
  attributes: [
    { label: 'Marka', value: 'Zara' },
    { label: 'Rozmiar', value: 'M' },
  ],
  categoryPath: ['Moda', 'Kurtki'],
  categoryAlternatives: [],
  photos: Array.from({ length: photoCount }, (_, i) => ({
    fileName: `photo-${i + 1}.jpg`,
    url: `/api/export/items/1/photos/${i + 1}`,
  })),
});
