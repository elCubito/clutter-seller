import { MARKETPLACE_LABELS, type Marketplace } from '../marketplaces';
import type { TransferData } from '../payload';
import { findByExactLabel, findByLabel, type FormControl } from './fields';
import { fillControl, fillPhotos, findRadio, formatPrice } from './fill';
import type { FormLabels } from './forms/form';
import { OLX_FORM } from './forms/olx';
import { VINTED_FORM } from './forms/vinted';
import type { FieldReport, TransferResult } from './report';

const FORMS: Record<Marketplace, FormLabels> = { OLX: OLX_FORM, VINTED: VINTED_FORM };

/**
 * Fills in the open form. The fields for attributes often appear only after the user picks a category, so the data
 * may be transferred to the same form again: what has already been filled in is then left alone, together with
 * any corrections of the user, and photos are not added twice.
 */
export class FormFiller {
  private last: { itemId: string; titleField: FormControl; filled: Set<string> } | null = null;

  constructor(private readonly document: Document) {}

  transfer(data: TransferData): TransferResult {
    const form = FORMS[data.marketplace];
    const titleField = findByLabel(this.document, form.title);
    const descriptionField = findByLabel(this.document, form.description);
    if (!titleField || !descriptionField) {
      return { recognized: false, fields: [] };
    }
    if (this.last?.itemId !== data.itemId || this.last.titleField !== titleField) {
      this.last = { itemId: data.itemId, titleField, filled: new Set() };
    }
    const { filled } = this.last;
    const report = (
      key: string,
      label: string,
      value: string,
      fill: () => boolean,
      note?: string,
    ): FieldReport => {
      if (filled.has(key) || fill()) {
        filled.add(key);
        return { label, value, status: 'filled' };
      }
      return { label, value, status: 'manual', ...(note ? { note } : {}) };
    };
    const choice = (key: string, label: string, labels: string[], value: string) =>
      report(key, label, value, () => {
        const control =
          findRadio(this.document, labels, value) ?? findByExactLabel(this.document, labels);
        return !!control && fillControl(control, value);
      });

    const price = findByExactLabel(this.document, form.price);
    const fields: FieldReport[] = [
      report('title', 'Tytuł', data.title, () => fillControl(titleField, data.title)),
      report('description', 'Opis', data.description, () =>
        fillControl(descriptionField, data.description),
      ),
      report(
        'price',
        'Cena',
        data.price.toFixed(2).replace('.', ','),
        () => !!price && fillControl(price, formatPrice(price, data.price)),
      ),
      {
        label: 'Kategoria',
        value: data.categoryPath.join(' > '),
        status: 'manual',
        note: `Podpowiedź. Wybierz kategorię na ${MARKETPLACE_LABELS[data.marketplace]}, a gdy pojawią się nowe pola, przenieś dane jeszcze raz.`,
      },
      choice('condition', 'Stan', form.condition, data.condition),
      choice('packageSize', 'Paczka', form.packageSize, data.packageSize),
      ...data.attributes.map(({ label, value }) =>
        choice(`attribute:${label}`, label, [label], value),
      ),
    ];
    // Last, because a form may redraw itself while it processes the photos.
    fields.push(this.photos(data, filled));
    return { recognized: true, fields };
  }

  private photos(data: TransferData, filled: Set<string>): FieldReport {
    const label = 'Zdjęcia';
    const count = data.photos.length;
    const value = String(count);
    if (filled.has('photos')) {
      return { label, value, status: 'filled' };
    }
    const taken = fillPhotos(this.document, data.photos.map(toFile));
    if (taken > 0) {
      // Also when only some fit: the next transfer would add the same ones again.
      filled.add('photos');
    }
    return taken === count
      ? { label, value, status: 'filled', note: 'Sprawdź, czy pojawiły się wszystkie.' }
      : { label, value, status: 'manual', note: `Dodano ${taken} z ${count}.` };
  }
}

function toFile({ fileName, base64 }: { fileName: string; base64: string }): File {
  const bytes = Uint8Array.from(atob(base64), (character) => character.charCodeAt(0));
  return new File([bytes], fileName, { type: 'image/jpeg' });
}
