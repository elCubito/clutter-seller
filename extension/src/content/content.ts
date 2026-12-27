import { marketplaceOf } from '../marketplaces';
import type { TransferData } from '../payload';
import type { TransferResult } from './report';
import { FormFiller } from './transfer';

declare global {
  var clutterSeller: { transfer(data: TransferData): TransferResult } | undefined;
}

const filler = new FormFiller(document);

// The popup injects this script before every transfer; the first copy remembers what has been filled in.
globalThis.clutterSeller ??= {
  transfer: (data) =>
    marketplaceOf(location.href) === data.marketplace
      ? filler.transfer(data)
      : { problem: 'NOT_THE_FORM', fields: [] },
};
