import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Listing, Marketplace } from '../core/items-api';
import { MARKETPLACE_LABELS, MARKETPLACES } from '../core/labels';
import { FormFiller } from './form-filler';

/** Where an approved item is listed and where it still waits. */
@Component({
  selector: 'app-listings-panel',
  imports: [CurrencyPipe, DatePipe, FormFiller, RouterLink],
  template: `
    <section class="card stack">
      <h2>Ogłoszenia</h2>
      @for (listing of listings(); track listing.marketplace) {
        @let name = labels[listing.marketplace];
        <div>
          <div class="row">
            <strong>{{ name }}</strong>
            @switch (listing.status) {
              @case ('PENDING') {
                <span class="badge warn">Do wystawienia</span>
              }
              @case ('ACTIVE') {
                <span class="badge">Wystawione {{ listing.listedAt | date: 'd MMM y' }}</span>
                @if (sold()) {
                  <span class="badge warn">Do zamknięcia</span>
                }
              }
              @case ('CLOSED') {
                <span class="badge neutral">
                  {{ listing.closeReason === 'SOLD' ? 'Sprzedane' : 'Zakończone' }}
                  {{ listing.closedAt | date: 'd MMM y' }}
                  @if (listing.soldPrice !== null) {
                    za {{ listing.soldPrice | currency: 'PLN' : 'symbol-narrow' : '1.0-2' }}
                  }
                </span>
              }
            }
            @if (listing.url; as url) {
              <a [href]="url" target="_blank" rel="noopener noreferrer">Otwórz na {{ name }} ↗</a>
            }
          </div>
          @if (listing.status === 'PENDING' && !sold()) {
            <app-form-filler
              [itemId]="itemId()"
              [marketplace]="listing.marketplace"
              (listed)="listed.emit()"
            />
            <form
              class="row"
              (submit)="
                $event.preventDefault();
                published.emit({ marketplace: listing.marketplace, url: link.value })
              "
            >
              <input
                #link
                type="url"
                required
                [attr.aria-label]="'Link do ogłoszenia na ' + name"
                placeholder="Po publikacji wklej tu link do ogłoszenia"
              />
              <button type="submit" [disabled]="busy()">Oznacz jako wystawione</button>
              <button type="button" [disabled]="busy()" (click)="dropped.emit(listing.marketplace)">
                Nie wystawiam na {{ name }}
              </button>
            </form>
          }
        </div>
      }
      @if (!sold()) {
        @for (marketplace of skipped(); track marketplace) {
          <div class="row">
            <strong>{{ labels[marketplace] }}</strong>
            <span class="badge neutral">Nie wystawiam</span>
            <button type="button" [disabled]="busy()" (click)="added.emit(marketplace)">
              Jednak wystaw na {{ labels[marketplace] }}
            </button>
          </div>
        }
      }
      @if (sold()) {
        <p class="muted">
          Pomyłkę cofniesz, a zakończone ogłoszenia oznaczysz w
          <a routerLink="/listings">Moich ogłoszeniach</a>.
        </p>
      }
    </section>
  `,
  styles: `
    form {
      margin-top: 0.5rem;
    }
    input {
      flex: 1 1 260px;
      width: auto;
    }
    h2 {
      margin: 0;
    }
  `,
})
export class ListingsPanel {
  readonly itemId = input.required<string>();
  readonly listings = input.required<Listing[]>();
  readonly busy = input(false);
  readonly published = output<{ marketplace: Marketplace; url: string }>();

  /** Claude has published an item, and its link is recorded. */
  readonly listed = output();

  /** The user does not want to list the item there. */
  readonly dropped = output<Marketplace>();
  readonly added = output<Marketplace>();

  protected readonly skipped = computed(() =>
    MARKETPLACES.filter((each) => !this.listings().some(({ marketplace }) => marketplace === each)),
  );
  protected readonly sold = computed(() =>
    this.listings().some(({ closeReason }) => closeReason === 'SOLD'),
  );
  protected readonly labels = MARKETPLACE_LABELS;
}
