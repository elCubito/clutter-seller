import { DatePipe } from '@angular/common';
import { Component, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { finalize, Observable } from 'rxjs';
import { errorMessage } from '../core/error-message';
import { ItemsApi } from '../core/items-api';
import { PhotoStrip } from './photo-strip';
import { StatusBadge } from './status-badge';

@Component({
  selector: 'app-item-page',
  imports: [DatePipe, PhotoStrip, RouterLink, StatusBadge],
  template: `
    <div class="stack">
      <a routerLink="/items">← Przedmioty</a>
      @if (actionError(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      @if (item.error(); as error) {
        <p class="notice error" role="alert">{{ errorMessage(error) }}</p>
      } @else if (item.hasValue()) {
        @let current = item.value();
        <div class="row spread">
          <h1>{{ current.note || 'Przedmiot bez notatki' }}</h1>
          <app-status-badge [status]="current.status" />
        </div>
        <p class="muted">Dodano {{ current.createdAt | date: 'd MMMM y, HH:mm' }}</p>
        <section class="card">
          <h2>Zdjęcia</h2>
          <app-photo-strip
            [itemId]="current.id"
            [photos]="current.photos"
            [busy]="busy() || item.isLoading()"
            (reordered)="reorder($event)"
          />
        </section>
        <div>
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
