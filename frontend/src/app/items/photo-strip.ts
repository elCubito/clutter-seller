import { Component, input, output } from '@angular/core';
import { Photo, photoUrl, thumbnailUrl } from '../core/items-api';

/** Photos of an item in order; emits the new order of ids when the user moves one. */
@Component({
  selector: 'app-photo-strip',
  template: `
    <ol>
      @for (photo of photos(); track photo.id; let i = $index, first = $first, last = $last) {
        <li>
          <a [href]="photoUrl(itemId(), photo.id)" target="_blank" rel="noopener">
            <img [src]="thumbnailUrl(itemId(), photo.id)" [alt]="'Zdjęcie ' + (i + 1)" />
          </a>
          @if (first) {
            <span class="badge">Główne</span>
          }
          <div class="row">
            <button
              type="button"
              [disabled]="first || busy()"
              (click)="move(i, -1)"
              [attr.aria-label]="'Przesuń zdjęcie ' + (i + 1) + ' wcześniej'"
            >
              ←
            </button>
            <button
              type="button"
              [disabled]="last || busy()"
              (click)="move(i, 1)"
              [attr.aria-label]="'Przesuń zdjęcie ' + (i + 1) + ' później'"
            >
              →
            </button>
          </div>
        </li>
      }
    </ol>
  `,
  styles: `
    ol {
      list-style: none;
      margin: 0;
      padding: 0;
      display: grid;
      gap: 0.75rem;
      grid-template-columns: repeat(auto-fill, minmax(140px, 1fr));
    }
    li {
      position: relative;
      display: grid;
      gap: 0.4rem;
    }
    img {
      width: 100%;
      aspect-ratio: 1;
      object-fit: cover;
      border-radius: var(--radius);
      border: 1px solid var(--line);
    }
    .badge {
      position: absolute;
      top: 0.5rem;
      left: 0.5rem;
    }
    button {
      flex: 1;
    }
  `,
})
export class PhotoStrip {
  readonly itemId = input.required<string>();
  readonly photos = input.required<Photo[]>();
  readonly busy = input(false);
  readonly reordered = output<string[]>();

  protected readonly photoUrl = photoUrl;
  protected readonly thumbnailUrl = thumbnailUrl;

  protected move(index: number, by: -1 | 1): void {
    const ids = this.photos().map((photo) => photo.id);
    [ids[index], ids[index + by]] = [ids[index + by], ids[index]];
    this.reordered.emit(ids);
  }
}
