import type { Marketplace } from './marketplaces';

/** An item waiting to be listed, as sent by `GET /api/export/items`. */
export interface ExportItem {
  id: string;
  title: string;
  price: number;
  pending: Marketplace[];
}

/** Values for the form of one marketplace, as sent by `GET /api/export/items/{id}?target=...`. */
export interface ExportPayload {
  itemId: string;
  marketplace: Marketplace;
  title: string;
  description: string;
  price: number;
  condition: string;
  packageSize: string;
  attributes: { label: string; value: string }[];
  categoryPath: string[];
  categoryAlternatives: string[][];
  photos: { fileName: string; url: string }[];
}

export interface PhotoFile {
  fileName: string;
  base64: string;
}

/** What the script in the page gets. Has to survive JSON, so photos are text. */
export interface TransferData extends Omit<ExportPayload, 'photos'> {
  photos: PhotoFile[];
}
