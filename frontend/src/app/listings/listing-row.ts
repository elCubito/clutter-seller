import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { thumbnailUrl } from '../core/items-api';
import { MARKETPLACE_LABELS } from '../core/labels';
import { ListingAction, ListingEntry } from '../core/listings-api';

/** One listing with everything that can be done with it. */
@Component({
  selector: 'app-listing-row',
  imports: [CurrencyPipe, DatePipe, RouterLink],
  templateUrl: './listing-row.html',
  styleUrl: './listing-row.css',
})
export class ListingRow {
  readonly listing = input.required<ListingEntry>();
  readonly busy = input(false);
  readonly recorded = output<ListingAction>();

  /** Which small form is open below the buttons. */
  protected readonly open = signal<'sale' | 'closure' | 'resumption' | 'url' | null>(null);

  protected readonly name = computed(() => MARKETPLACE_LABELS[this.listing().marketplace]);
  protected readonly thumbnailUrl = thumbnailUrl;

  /** Listings change only in an approved item. */
  protected readonly locked = computed(
    () => !['APPROVED', 'LISTED', 'SOLD', 'ARCHIVED'].includes(this.listing().itemStatus),
  );
  protected readonly age = computed(() => {
    const { days } = this.listing();
    return days === 1 ? '1 dzień' : `${days} dni`;
  });

  protected toggle(form: 'sale' | 'closure' | 'resumption' | 'url'): void {
    this.open.update((current) => (current === form ? null : form));
  }

  protected submitSale(event: Event, price: HTMLInputElement): void {
    event.preventDefault();
    this.record({ type: 'sale', price: price.value === '' ? null : price.valueAsNumber });
  }

  protected submitUrl(event: Event, type: 'resumption' | 'url', url: string): void {
    event.preventDefault();
    this.record({ type, url: url.trim() });
  }

  protected record(action: ListingAction): void {
    this.recorded.emit(action);
  }
}
