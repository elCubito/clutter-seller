import { DatePipe } from '@angular/common';
import { Component, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { finalize, Observable } from 'rxjs';
import { errorMessage } from '../core/error-message';
import { FailureReason, isWaitingForAi, ItemsApi, refreshDelay } from '../core/items-api';
import { autoReload } from '../core/auto-reload';
import { DraftView } from './draft-view';
import { PhotoStrip } from './photo-strip';
import { StatusBadge } from './status-badge';

const FAILURES: Record<FailureReason, string> = {
  INVALID_OUTPUT:
    'AI nie przygotowało poprawnego opisu. Spróbuj ponownie, ewentualnie z lepszymi zdjęciami.',
  TIMEOUT: 'AI nie zdążyło odpowiedzieć. Spróbuj ponownie.',
  RATE_LIMITED:
    'Wyczerpany limit subskrypcji Claude. Aplikacja sama spróbuje ponownie za jakiś czas.',
  UNAVAILABLE:
    'Nie można połączyć się z AI. Sprawdź internet i token CLAUDE_CODE_OAUTH_TOKEN, potem spróbuj ponownie.',
};

@Component({
  selector: 'app-item-page',
  imports: [DatePipe, DraftView, PhotoStrip, RouterLink, StatusBadge],
  template: `
    <div class="stack">
      <a routerLink="/items">← Przedmioty</a>
      @if (actionError(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      @if (item.error(); as error) {
        <p class="notice error" role="alert">{{ errorMessage(error) }}</p>
        <div>
          <button type="button" (click)="item.reload()">Spróbuj ponownie</button>
        </div>
      } @else if (item.hasValue()) {
        @let current = item.value();
        <div class="row spread">
          <h1>{{ current.draft?.title || current.note || 'Przedmiot bez notatki' }}</h1>
          <app-status-badge [status]="current.status" />
        </div>
        <p class="muted">Dodano {{ current.createdAt | date: 'd MMMM y, HH:mm' }}</p>
        @if (current.failureReason; as reason) {
          <p class="notice error">{{ failureText(reason) }}</p>
        } @else if (isWaitingForAi(current.status)) {
          <p class="notice" role="status">
            AI przygotowuje opis. Zwykle trwa to około minuty, a strona odświeży się sama.
          </p>
        }
        @if (current.draft; as draft) {
          <app-draft-view [draft]="draft" />
        }
        @if (current.note && current.draft) {
          <p class="muted">Twoja notatka: {{ current.note }}</p>
        }
        <section class="card">
          <h2>Zdjęcia</h2>
          <app-photo-strip
            [itemId]="current.id"
            [photos]="current.photos"
            [busy]="busy() || item.isLoading()"
            (reordered)="reorder($event)"
          />
        </section>
        <div class="row">
          @if (current.status === 'READY_FOR_REVIEW' || current.status === 'GENERATION_FAILED') {
            <button type="button" [disabled]="busy()" (click)="generate()">
              {{ current.draft ? 'Wygeneruj ponownie' : 'Spróbuj ponownie' }}
            </button>
          }
          <button type="button" class="danger" [disabled]="busy()" (click)="delete()">
            Usuń przedmiot
          </button>
        </div>
      } @else {
        <p role="status">Wczytuję…</p>
      }
    </div>
  `,
})
export class ItemPage {
  private readonly api = inject(ItemsApi);
  private readonly router = inject(Router);

  /** From the route. */
  readonly id = input.required<string>();

  protected readonly item = this.api.details(this.id);
  protected readonly busy = signal(false);
  protected readonly actionError = signal('');
  protected readonly errorMessage = errorMessage;
  protected readonly isWaitingForAi = isWaitingForAi;

  constructor() {
    autoReload(this.item, (item) => refreshDelay(item.status));
  }

  protected failureText(reason: FailureReason): string {
    return FAILURES[reason];
  }

  protected generate(): void {
    const replaces = this.item.value()?.draft;
    if (!replaces || confirm('Zastąpić obecny opis nowym?')) {
      this.run(this.api.generate(this.id()), () => this.item.reload());
    }
  }

  protected reorder(photoIds: string[]): void {
    this.run(this.api.reorderPhotos(this.id(), photoIds), () => this.item.reload());
  }

  protected delete(): void {
    if (confirm('Usunąć przedmiot razem ze zdjęciami? Tego nie da się cofnąć.')) {
      this.run(this.api.delete(this.id()), () => this.router.navigate(['/items']));
    }
  }

  private run<T>(action: Observable<T>, onSuccess: (result: T) => void): void {
    this.busy.set(true);
    this.actionError.set('');
    action.pipe(finalize(() => this.busy.set(false))).subscribe({
      next: onSuccess,
      error: (error: unknown) => this.actionError.set(errorMessage(error)),
    });
  }
}
