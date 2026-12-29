import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, inject, input, linkedSignal, signal, viewChild } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { finalize, Observable, of, switchMap } from 'rxjs';
import { autoReload } from '../core/auto-reload';
import { errorMessage } from '../core/error-message';
import {
  isWaitingForAi,
  ItemDetails,
  ItemsApi,
  Marketplace,
  itemRefreshDelay,
} from '../core/items-api';
import { AI_FAILURES, MARKETPLACE_LABELS } from '../core/labels';
import { ListingsApi } from '../core/listings-api';
import { DraftForm, Review } from './draft-form';
import { DraftView } from './draft-view';
import { ListingsPanel } from './listings-panel';
import { PhotoStrip } from './photo-strip';
import { PriceCard } from './price-card';
import { Sale, SaleForm } from './sale-form';
import { StatusBadge } from './status-badge';

@Component({
  selector: 'app-item-page',
  imports: [
    CurrencyPipe,
    DatePipe,
    DraftForm,
    DraftView,
    ListingsPanel,
    PhotoStrip,
    PriceCard,
    RouterLink,
    SaleForm,
    StatusBadge,
  ],
  host: { '(window:beforeunload)': 'warnBeforeUnload($event)' },
  template: `
    <div class="stack">
      <a routerLink="/items">← Przedmioty</a>
      @if (item.error(); as error) {
        <p class="notice error" role="alert">{{ errorMessage(error) }}</p>
        <div>
          <button type="button" (click)="item.reload()">Spróbuj ponownie</button>
        </div>
      }
      @if (shown(); as current) {
        <div class="row spread">
          <h1>{{ current.draft?.title || current.note || 'Przedmiot bez notatki' }}</h1>
          <app-status-badge [status]="current.status" />
        </div>
        <p class="muted">Dodano {{ current.createdAt | date: 'd MMMM y, HH:mm' }}</p>
        @if (current.failureReason; as reason) {
          <p class="notice error">{{ failures[reason] }}</p>
        } @else if (isWaitingForAi(current.status)) {
          <p class="notice" role="status">
            AI przygotowuje opis. Zwykle trwa to około minuty, a strona odświeży się sama.
          </p>
        }
        @if (current.note && current.draft) {
          <p class="muted">Twoja notatka: {{ current.note }}</p>
        }

        <section class="card">
          <h2>Zdjęcia</h2>
          <app-photo-strip
            [itemId]="current.id"
            [photos]="current.photos"
            [busy]="locked()"
            (reordered)="reorder($event)"
          />
        </section>

        @if (current.status === 'READY_FOR_REVIEW') {
          @if (current.approvedAutomatically) {
            <div class="notice" role="status">
              <p>
                Gdy tylko będzie znana cena, przedmiot zostanie sam opublikowany ({{
                  names(current.wantedMarketplaces)
                }}).
              </p>
              <button type="button" [disabled]="locked()" (click)="leaveToUser()">
                Najpierw sam sprawdzę
              </button>
            </div>
          } @else if (current.wantedMarketplaces.length > 0) {
            <p class="notice" role="status">
              Sprawdź opis i cenę. Po zatwierdzeniu przedmiot zostanie sam opublikowany.
            </p>
          }
          <app-price-card [itemId]="current.id" (suggested)="suggestedPrice.set($event)" />
          @if (current.approvedAutomatically) {
            <!-- Changes made now could come too late. -->
            <app-draft-view [draft]="current.draft!" />
          } @else {
            <app-draft-form
              [item]="current"
              [limits]="limits.hasValue() ? limits.value() : []"
              [suggestedPrice]="suggestedPrice()"
              [busy]="locked()"
              (submitted)="review($event)"
            />
          }
        } @else if (current.draft; as draft) {
          @if (current.listings.length > 0) {
            <app-listings-panel
              [itemId]="current.id"
              [listings]="current.listings"
              [busy]="locked()"
              (published)="publish($event.marketplace, $event.url)"
              (listed)="item.reload()"
              (dropped)="drop($event)"
              (added)="add($event)"
            />
          }
          @if (canBeSold(current)) {
            <app-sale-form
              [listings]="current.listings"
              [price]="current.price"
              [busy]="locked()"
              (sold)="sell($event)"
            />
          }
          @if (current.price !== null) {
            <p class="price">
              Cena: {{ current.price | currency: 'PLN' : 'symbol-narrow' : '1.0-2' }}
            </p>
          }
          <app-draft-view [draft]="draft" />
        }

        @if (saved()) {
          <p class="notice" role="status">Zapisano.</p>
        }
        @if (actionError(); as message) {
          <p class="notice error" role="alert">{{ message }}</p>
        }
        <div class="row">
          @if (current.status === 'APPROVED') {
            <button type="button" [disabled]="locked()" (click)="reopen()">
              Popraw opis lub cenę
            </button>
          }
          @if (current.status === 'READY_FOR_REVIEW' || current.status === 'GENERATION_FAILED') {
            <button type="button" [disabled]="locked()" (click)="generate()">
              {{ current.draft ? 'Wygeneruj ponownie' : 'Spróbuj ponownie' }}
            </button>
          }
          <button type="button" class="danger" [disabled]="locked()" (click)="delete()">
            Usuń przedmiot
          </button>
        </div>
      } @else if (!item.error()) {
        <p role="status">Wczytuję…</p>
      }
    </div>
  `,
  styles: `
    .price {
      font-size: 1.2rem;
      font-weight: 700;
      margin: 0;
    }
  `,
})
export class ItemPage {
  private readonly api = inject(ItemsApi);
  private readonly listingsApi = inject(ListingsApi);
  private readonly router = inject(Router);

  /** From the route. */
  readonly id = input.required<string>();

  protected readonly item = this.api.details(this.id);
  /** The last loaded state, kept when a reload fails, so that unsaved changes in the form survive. */
  protected readonly shown = linkedSignal<ItemDetails | undefined, ItemDetails | undefined>({
    source: () => (this.item.hasValue() ? this.item.value() : undefined),
    computation: (loaded, previous) => loaded ?? previous?.value,
  });
  protected readonly limits = this.api.marketplaces();
  protected readonly suggestedPrice = signal<number | null>(null);
  protected readonly busy = signal(false);
  /** Until the page shows the result of an action, the next one would work on outdated data. */
  protected readonly locked = computed(() => this.busy() || this.item.isLoading());
  protected readonly saved = signal(false);
  protected readonly actionError = signal('');
  protected readonly errorMessage = errorMessage;
  protected readonly failures = AI_FAILURES;
  protected readonly names = (marketplaces: Marketplace[]) =>
    marketplaces.map((marketplace) => MARKETPLACE_LABELS[marketplace]).join(', ');
  protected readonly isWaitingForAi = isWaitingForAi;

  private readonly form = viewChild(DraftForm);
  private deleted = false;

  constructor() {
    autoReload(this.item, itemRefreshDelay);
  }

  /** Used by the router. */
  confirmLeaving(): boolean {
    return (
      this.deleted ||
      !this.form()?.dirty ||
      confirm('Masz niezapisane zmiany. Wyjść bez zapisywania?')
    );
  }

  protected warnBeforeUnload(event: BeforeUnloadEvent): void {
    if (this.form()?.dirty) {
      event.preventDefault();
    }
  }

  protected review({ marketplaces, ...edited }: Review): void {
    const id = this.id();
    this.run(
      this.api.edit(id, edited).pipe(
        switchMap(({ version }) => {
          // Stored even if the approval fails.
          this.form()?.markSaved(version);
          return marketplaces ? this.api.approve(id, marketplaces) : of(undefined);
        }),
      ),
      () => {
        this.saved.set(!marketplaces);
        this.item.reload();
      },
    );
  }

  protected leaveToUser(): void {
    this.run(this.api.leaveToUser(this.id()), () => this.item.reload());
  }

  protected reopen(): void {
    this.run(this.api.reopen(this.id()), () => this.item.reload());
  }

  protected publish(marketplace: Marketplace, url: string): void {
    this.run(this.api.publish(this.id(), marketplace, url), () => this.item.reload());
  }

  protected drop(marketplace: Marketplace): void {
    this.run(this.api.dropMarketplace(this.id(), marketplace), () => this.item.reload());
  }

  protected add(marketplace: Marketplace): void {
    this.run(this.api.addMarketplace(this.id(), marketplace), () => this.item.reload());
  }

  protected canBeSold({ status, listings }: ItemDetails): boolean {
    return status !== 'SOLD' && listings.some((listing) => listing.status === 'ACTIVE');
  }

  protected sell({ marketplace, price }: Sale): void {
    this.run(
      this.listingsApi.record({ itemId: this.id(), marketplace }, { type: 'sale', price }),
      () => this.item.reload(),
    );
  }

  protected generate(): void {
    const replaces = this.shown()?.draft;
    if (!replaces || confirm('Zastąpić obecny opis nowym? Twoje poprawki przepadną.')) {
      this.run(this.api.generate(this.id()), () => {
        this.suggestedPrice.set(null);
        this.item.reload();
      });
    }
  }

  protected reorder(photoIds: string[]): void {
    this.run(this.api.reorderPhotos(this.id(), photoIds), () => this.item.reload());
  }

  protected delete(): void {
    if (confirm('Usunąć przedmiot razem ze zdjęciami? Tego nie da się cofnąć.')) {
      this.run(this.api.delete(this.id()), () => {
        this.deleted = true;
        this.router.navigate(['/items']);
      });
    }
  }

  private run<T>(action: Observable<T>, onSuccess: (result: T) => void): void {
    this.busy.set(true);
    this.saved.set(false);
    this.actionError.set('');
    action.pipe(finalize(() => this.busy.set(false))).subscribe({
      next: onSuccess,
      error: (error: unknown) => this.actionError.set(errorMessage(error)),
    });
  }
}
