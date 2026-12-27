import { Component, computed, input, linkedSignal, output } from '@angular/core';
import { Listing, Marketplace } from '../core/items-api';
import { MARKETPLACE_LABELS } from '../core/labels';

export interface Sale {
  marketplace: Marketplace;
  price: number | null;
}

/** Records where an item has been sold and for how much. */
@Component({
  selector: 'app-sale-form',
  template: `
    <section class="card">
      <h2>Sprzedane?</h2>
      <form class="row" (submit)="$event.preventDefault(); submit(amount)">
        <label>
          Gdzie
          <select #place (change)="choose(place.value)">
            <option value="" [selected]="!marketplace()">Wybierz serwis</option>
            @for (option of active(); track option) {
              <option [value]="option" [selected]="option === marketplace()">
                {{ labels[option] }}
              </option>
            }
          </select>
        </label>
        <label>
          Ostateczna kwota (zł)
          <input
            #amount
            type="number"
            min="0.01"
            max="99999999"
            step="0.01"
            inputmode="decimal"
            [value]="price() ?? ''"
          />
        </label>
        <button type="submit" class="primary" [disabled]="busy() || !marketplace()">
          Zapisz sprzedaż
        </button>
      </form>
    </section>
  `,
  styles: `
    form {
      align-items: end;
    }
    label {
      flex: 1 1 180px;
      max-width: 320px;
    }
  `,
})
export class SaleForm {
  readonly listings = input.required<Listing[]>();
  /** Asking price, which the final one usually equals. */
  readonly price = input.required<number | null>();
  readonly busy = input(false);
  readonly sold = output<Sale>();

  protected readonly active = computed(() =>
    this.listings()
      .filter(({ status }) => status === 'ACTIVE')
      .map(({ marketplace }) => marketplace),
  );
  /** With several listings the user has to choose, so that a sale is not recorded in the wrong place. */
  protected readonly marketplace = linkedSignal<Marketplace | null>(() =>
    this.active().length === 1 ? this.active()[0] : null,
  );
  protected readonly labels = MARKETPLACE_LABELS;

  protected choose(value: string): void {
    this.marketplace.set((value || null) as Marketplace | null);
  }

  protected submit(amount: HTMLInputElement): void {
    const marketplace = this.marketplace();
    if (marketplace) {
      this.sold.emit({
        marketplace,
        price: amount.value === '' ? null : amount.valueAsNumber,
      });
    }
  }
}
