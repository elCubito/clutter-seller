import { CurrencyPipe } from '@angular/common';
import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { finalize } from 'rxjs';
import { errorMessage } from '../core/error-message';
import { ItemsApi } from '../core/items-api';
import { AI_FAILURES } from '../core/labels';
import { autoReload } from '../core/auto-reload';

const SHOWN_OFFERS = 5;

/** Prices of similar offers with the suggested price. */
@Component({
  selector: 'app-price-card',
  imports: [CurrencyPipe],
  template: `
    <section class="card">
      <h2>Ceny podobnych rzeczy</h2>
      @if (error() || prices.error()) {
        <p class="notice error" role="alert">{{ error() || errorMessage(prices.error()) }}</p>
      }
      @if (details(); as details) {
        @if (details.status === 'PENDING') {
          <p role="status">AI szuka podobnych ofert. Możesz w tym czasie sprawdzić opis.</p>
        } @else if (details.failureReason; as reason) {
          <p class="notice error">{{ failures[reason] }}</p>
        } @else if (!details.statistics) {
          <p>Nie znaleziono podobnych ofert.</p>
        }
        @if (details.statistics; as statistics) {
          <p class="suggested">
            Sugerowana cena:
            {{ details.suggestedPrice | currency: 'PLN' : 'symbol-narrow' : '1.0-2' }}
          </p>
          <p>
            Ofert: {{ statistics.count }}, od
            {{ statistics.min | currency: 'PLN' : 'symbol-narrow' : '1.0-2' }} do
            {{ statistics.max | currency: 'PLN' : 'symbol-narrow' : '1.0-2' }}, średnio
            {{ statistics.average | currency: 'PLN' : 'symbol-narrow' : '1.0-2' }}.
            @if (statistics.count >= 4) {
              Połowa mieści się między
              {{ statistics.lowerQuartile | currency: 'PLN' : 'symbol-narrow' : '1.0-2' }} a
              {{ statistics.upperQuartile | currency: 'PLN' : 'symbol-narrow' : '1.0-2' }}.
            }
            @if (statistics.rejected > 0) {
              Pominięto skrajne ceny: {{ statistics.rejected }}.
            }
          </p>
          <ul>
            @for (
              offer of showAll() ? details.offers : details.offers.slice(0, shown);
              track offer.url
            ) {
              <li>
                <strong>{{ offer.price | currency: 'PLN' : 'symbol-narrow' : '1.0-2' }}</strong>
                <a [href]="offer.url" target="_blank" rel="noopener noreferrer">{{
                  offer.title
                }}</a>
                <span class="muted">
                  {{ offer.source }}{{ offer.condition ? ', ' + offer.condition : '' }}
                </span>
              </li>
            }
          </ul>
          @if (!showAll() && details.offers.length > shown) {
            <button type="button" (click)="showAll.set(true)">
              Pokaż wszystkie ({{ details.offers.length }})
            </button>
          }
        }
      }
      @if (prices.error()) {
        <button type="button" (click)="prices.reload()">Wczytaj ponownie</button>
      } @else if (!prices.isLoading() && details()?.status !== 'PENDING') {
        <button type="button" [disabled]="busy()" (click)="search()">
          {{ details() ? 'Sprawdź ceny ponownie' : 'Sprawdź ceny' }}
        </button>
      }
    </section>
  `,
  styles: `
    .suggested {
      font-size: 1.2rem;
      font-weight: 700;
      margin: 0;
    }
    ul {
      padding-left: 1.2rem;
    }
    li {
      margin-bottom: 0.3rem;
      overflow-wrap: anywhere;
    }
    button {
      margin-right: 0.6rem;
    }
  `,
})
export class PriceCard {
  private readonly api = inject(ItemsApi);

  readonly itemId = input.required<string>();

  /** Emits when it is known what price to suggest. */
  readonly suggested = output<number>();

  protected readonly prices = this.api.prices(this.itemId);
  /** Reading the value of a failed resource throws. */
  protected readonly details = computed(() =>
    this.prices.hasValue() ? this.prices.value() : null,
  );
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly showAll = signal(false);
  protected readonly shown = SHOWN_OFFERS;
  protected readonly failures = AI_FAILURES;
  protected readonly errorMessage = errorMessage;

  constructor() {
    effect(() => {
      const price = this.details()?.suggestedPrice;
      if (price != null) {
        this.suggested.emit(price);
      }
    });
    autoReload(this.prices, (prices) => {
      if (prices?.status === 'PENDING') {
        return 3_000;
      }
      // The server tries again by itself, but not soon.
      return prices?.failureReason === 'RATE_LIMITED' ? 60_000 : null;
    });
  }

  protected search(): void {
    this.busy.set(true);
    this.error.set('');
    this.api
      .findPrices(this.itemId())
      .pipe(finalize(() => this.busy.set(false)))
      .subscribe({
        next: () => this.prices.reload(),
        error: (error: unknown) => this.error.set(errorMessage(error)),
      });
  }
}
