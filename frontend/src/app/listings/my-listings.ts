import { Component, inject, linkedSignal, signal } from '@angular/core';
import { finalize } from 'rxjs';
import { errorMessage } from '../core/error-message';
import { Marketplace } from '../core/items-api';
import { MARKETPLACE_LABELS, MARKETPLACES } from '../core/labels';
import {
  ListingAction,
  ListingEntry,
  ListingFilter,
  ListingOverview,
  ListingsApi,
  ListingTab,
} from '../core/listings-api';
import { ListingRow } from './listing-row';

const EMPTY: Record<ListingTab, string> = {
  ACTIVE: 'Nie ma tu aktywnych ogłoszeń.',
  TO_CLOSE: 'Nic nie czeka na zamknięcie.',
  CLOSED: 'Nie ma tu zamkniętych ogłoszeń.',
};

/** What is listed, what has been sold and what still has to be closed. */
@Component({
  selector: 'app-my-listings',
  imports: [ListingRow],
  template: `
    <div class="stack">
      <h1>Moje ogłoszenia</h1>
      <div class="row" role="group" aria-label="Które ogłoszenia">
        @for (tab of tabs; track tab.view) {
          <button
            type="button"
            [class.primary]="filter().view === tab.view"
            [attr.aria-pressed]="filter().view === tab.view"
            (click)="show({ view: tab.view })"
          >
            {{ tab.label }}
            @if (shown(); as overview) {
              ({{ overview.counts[tab.view] }})
            }
          </button>
        }
      </div>
      <div class="row filters">
        <label>
          Szukaj w tytułach
          <input #title type="search" [value]="filter().title" (input)="search(title.value)" />
        </label>
        <label>
          Serwis
          <select #marketplace (change)="showMarketplace(marketplace.value)">
            <option value="">Wszystkie</option>
            @for (option of marketplaces; track option) {
              <option [value]="option">{{ marketplaceLabels[option] }}</option>
            }
          </select>
        </label>
      </div>

      @if (filter().view === 'TO_CLOSE') {
        <p class="muted">
          Te rzeczy sprzedały się w innym serwisie. Zakończ ogłoszenie na stronie serwisu, a potem
          oznacz je tutaj jako zamknięte.
        </p>
      }
      @if (actionError(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      @if (overview.error(); as error) {
        <p class="notice error" role="alert">{{ errorMessage(error) }}</p>
        <div><button type="button" (click)="overview.reload()">Spróbuj ponownie</button></div>
      } @else if (shown(); as current) {
        <ul class="stack">
          @for (listing of current.listings; track key(listing)) {
            <li>
              <app-listing-row
                [listing]="listing"
                [busy]="busy() || overview.isLoading()"
                (recorded)="record(listing, $event)"
              />
            </li>
          } @empty {
            <li class="card">{{ empty[filter().view] }}</li>
          }
        </ul>
      } @else {
        <p role="status">Wczytuję…</p>
      }
    </div>
  `,
  styles: `
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    p {
      margin: 0;
    }
    .filters label:first-child {
      flex: 1 1 220px;
    }
  `,
})
export class MyListings {
  private readonly api = inject(ListingsApi);

  protected readonly filter = signal<ListingFilter>({ view: 'ACTIVE', marketplace: '', title: '' });
  private readonly revision = signal(0);
  protected readonly overview = this.api.overview(this.filter, this.revision);
  /** Stays in place while the next result is loading, so that the page does not jump. */
  protected readonly shown = linkedSignal<ListingOverview | undefined, ListingOverview | undefined>(
    {
      source: () => (this.overview.hasValue() ? this.overview.value() : undefined),
      computation: (loaded, previous) => loaded ?? previous?.value,
    },
  );
  protected readonly busy = signal(false);
  protected readonly actionError = signal('');

  protected readonly tabs: { view: ListingTab; label: string }[] = [
    { view: 'ACTIVE', label: 'Aktywne' },
    { view: 'TO_CLOSE', label: 'Do zamknięcia' },
    { view: 'CLOSED', label: 'Zamknięte' },
  ];
  protected readonly marketplaces = MARKETPLACES;
  protected readonly marketplaceLabels = MARKETPLACE_LABELS;
  protected readonly empty = EMPTY;
  protected readonly errorMessage = errorMessage;

  private searchDelay?: ReturnType<typeof setTimeout>;

  /** Changes with the listing, so that a form left open does not outlive the action. */
  protected key({ itemId, marketplace, view, url, listedAt }: ListingEntry): string {
    return [itemId, marketplace, view, url, listedAt].join(' ');
  }

  protected show(change: Partial<ListingFilter>): void {
    this.actionError.set('');
    this.filter.update((filter) => ({ ...filter, ...change }));
  }

  protected showMarketplace(value: string): void {
    this.show({ marketplace: value as Marketplace | '' });
  }

  protected search(title: string): void {
    clearTimeout(this.searchDelay);
    this.searchDelay = setTimeout(() => this.show({ title }), 250);
  }

  protected record(listing: ListingEntry, action: ListingAction): void {
    this.busy.set(true);
    this.actionError.set('');
    this.api
      .record(listing, action)
      .pipe(finalize(() => this.busy.set(false)))
      .subscribe({
        next: () => this.revision.update((revision) => revision + 1),
        error: (error: unknown) => this.actionError.set(errorMessage(error)),
      });
  }
}
