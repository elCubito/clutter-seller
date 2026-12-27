import { marketplaceOf } from '../marketplaces';
import type { TransferData } from '../payload';
import { findByLabel } from './fields';

export type TransferResult = { recognized: boolean };

/** Entry point called by the popup after the user clicks "Przenieś dane". */
function transfer(data: TransferData): TransferResult {
  const recognized =
    marketplaceOf(location.href) === data.marketplace &&
    findByLabel(document, ['Tytuł', 'Tytuł ogłoszenia']) !== null &&
    findByLabel(document, ['Opis', 'Opis ogłoszenia']) !== null;
  if (recognized) {
    console.log('Clutter Seller: received', data);
  }
  return { recognized };
}

declare global {
  var clutterSeller: { transfer: typeof transfer } | undefined;
}

globalThis.clutterSeller = { transfer };
