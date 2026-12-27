import { MARKETPLACE_LABELS, type Marketplace } from '../marketplaces';
import type { TransferData } from '../payload';
import { findByExactLabel, findByLabel, type FormControl } from './fields';
import { fillControl, fillPhotos, findRadio, formatPrice } from './fill';
import type { FormLabels } from './forms/form';
import { OLX_FORM } from './forms/olx';
import { VINTED_FORM } from './forms/vinted';
import type { FieldReport, TransferResult } from './report';

const FORMS: Record<Marketplace, FormLabels> = { OLX: OLX_FORM, VINTED: VINTED_FORM };

/** What has been put into the open form so far. */
interface FilledForm {
  itemId: string;
  /** Tells this form from one opened later on the same page. */
  titleField: FormControl;
  controls: Map<string, { control: FormControl; value: string }>;
  /** Null until the photos have been handed over. */
  photosTaken: number | null;
}

/**
 * Fills in the open form. The fields for attributes often appear only after the user picks a category, so the data
 * may be transferred to the same form again: a field that already got the same value is then left alone, together
 * with any correction of the user, and photos are not added twice.
 */
export class FormFiller {
  private filled: FilledForm | null = null;

  constructor(private readonly document: Document) {}

  transfer(data: TransferData): TransferResult {
    const labels = FORMS[data.marketplace];
    const titleField = findByLabel(this.document, labels.title);
    const descriptionField = findByLabel(this.document, labels.description);
    if (!titleField || !descriptionField) {
      return { problem: 'NOT_THE_FORM', fields: [] };
    }
    if (this.filled?.titleField !== titleField) {
      this.filled = { itemId: data.itemId, titleField, controls: new Map(), photosTaken: null };
    } else if (this.filled.itemId !== data.itemId) {
      // Photos and attributes of the other item cannot be reliably removed from outside.
      return { problem: 'OTHER_ITEM', fields: [] };
    }
    const { controls } = this.filled;

    const report = (
      key: string,
      label: string,
      control: FormControl | null,
      value: string,
      shown = value,
    ): FieldReport => {
      const previous = controls.get(key);
      const done = control && previous?.control === control && previous.value === value;
      if (done || (control && fillControl(control, value))) {
        controls.set(key, { control, value });
        return { label, value: shown, status: 'filled' };
      }
      return { label, value: shown, status: 'manual' };
    };
    const choice = (key: string, label: string, groupLabels: string[], value: string) =>
      report(
        key,
        label,
        findRadio(this.document, groupLabels, value) ??
          findByExactLabel(this.document, groupLabels),
        value,
      );

    const price = findByExactLabel(this.document, labels.price);
    const fields: FieldReport[] = [
      report('title', 'Tytuł', titleField, data.title),
      report('description', 'Opis', descriptionField, data.description),
      report(
        'price',
        'Cena',
        price,
        price ? formatPrice(price, data.price) : '',
        data.price.toFixed(2).replace('.', ','),
      ),
      {
        label: 'Kategoria',
        value: data.categoryPath.join(' > '),
        status: 'manual',
        note: `Podpowiedź. Wybierz kategorię na ${MARKETPLACE_LABELS[data.marketplace]}, a gdy pojawią się nowe pola, przenieś dane jeszcze raz.`,
      },
      choice('condition', 'Stan', labels.condition, data.condition),
      choice('packageSize', 'Paczka', labels.packageSize, data.packageSize),
      ...data.attributes.map(({ label, value }) =>
        choice(`attribute:${label}`, label, [label], value),
      ),
    ];
    // Last, because a form may redraw itself while it processes the photos.
    fields.push(this.photos(data, this.filled));
    return { problem: null, fields };
  }

  private photos(data: TransferData, filled: FilledForm): FieldReport {
    const label = 'Zdjęcia';
    const count = data.photos.length;
    const value = String(count);
    if (filled.photosTaken === null) {
      const taken = fillPhotos(this.document, data.photos.map(toFile));
      // When there was no field for them, the next transfer may find it.
      filled.photosTaken = taken > 0 ? taken : null;
    }
    const taken = filled.photosTaken ?? 0;
    return taken >= count
      ? { label, value, status: 'filled', note: 'Sprawdź, czy pojawiły się wszystkie.' }
      : { label, value, status: 'manual', note: `Dodano ${taken} z ${count}.` };
  }
}

function toFile({ fileName, base64 }: { fileName: string; base64: string }): File {
  const bytes = Uint8Array.from(atob(base64), (character) => character.charCodeAt(0));
  return new File([bytes], fileName, { type: 'image/jpeg' });
}
