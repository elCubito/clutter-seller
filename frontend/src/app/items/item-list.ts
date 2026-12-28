import { DatePipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { errorMessage } from '../core/error-message';
import { ItemsApi, itemRefreshDelay, thumbnailUrl } from '../core/items-api';
import { autoReload } from '../core/auto-reload';
import { StatusBadge } from './status-badge';

@Component({
  selector: 'app-item-list',
  imports: [DatePipe, RouterLink, StatusBadge],
  template: `
    <div class="stack">
      <div class="row spread">
        <h1>Przedmioty</h1>
        <a class="button primary" routerLink="/new">+ Nowy przedmiot</a>
      </div>
      @if (items.error(); as error) {
        <p class="notice error" role="alert">{{ errorMessage(error) }}</p>
        <button type="button" (click)="items.reload()">Spróbuj ponownie</button>
      } @else if (items.hasValue()) {
        <ul>
          @for (item of items.value(); track item.id) {
            <li>
              <a class="card" [routerLink]="['/items', item.id]">
                @if (item.mainPhotoId; as photoId) {
                  <img [src]="thumbnailUrl(item.id, photoId)" alt="" loading="lazy" />
                }
                <span class="text">
                  <strong>{{ item.title || item.note || 'Bez notatki' }}</strong>
                  <app-status-badge [status]="item.status" />
                  <span class="muted">
                    {{ item.createdAt | date: 'd MMM y, HH:mm' }} · zdjęcia: {{ item.photoCount }}
                  </span>
                </span>
              </a>
            </li>
          } @empty {
            <li class="card">Nie masz jeszcze żadnych przedmiotów. Zacznij od zrobienia zdjęć.</li>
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
      display: grid;
      gap: 0.75rem;
      grid-template-columns: repeat(auto-fill, minmax(min(100%, 320px), 1fr));
    }
    a.card {
      display: flex;
      gap: 0.9rem;
      padding: 0.75rem;
      color: inherit;
      text-decoration: none;
      height: 100%;
    }
    a.card:hover {
      border-color: var(--accent);
    }
    img {
      width: 88px;
      height: 88px;
      flex: none;
      object-fit: cover;
      border-radius: 6px;
    }
    .text {
      display: grid;
      gap: 0.25rem;
      align-content: start;
      justify-items: start;
      min-width: 0;
      font-size: 0.95rem;
    }
    strong {
      overflow-wrap: anywhere;
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
  `,
})
export class ItemList {
  protected readonly items = inject(ItemsApi).list();

  constructor() {
    autoReload(this.items, (items) =>
      items
        .map((item) => itemRefreshDelay(item))
        .reduce((a, b) => (a === null || b === null ? (a ?? b) : Math.min(a, b)), null),
    );
  }

  protected readonly errorMessage = errorMessage;
  protected readonly thumbnailUrl = thumbnailUrl;
}
