import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { finalize } from 'rxjs';
import { errorMessage } from '../core/error-message';
import { ItemsApi } from '../core/items-api';

interface PickedPhoto {
  file: File;
  previewUrl: string;
}

/** The phone screen: take photos, optionally add a note, send. */
@Component({
  selector: 'app-new-item',
  template: `
    <form class="stack" (submit)="$event.preventDefault(); send()">
      <h1>Nowy przedmiot</h1>
      @if (sent()) {
        <p class="notice" role="status">Wysłano. Możesz od razu dodać następny przedmiot.</p>
      }
      <div class="row pickers">
        <label class="button" [class.primary]="photos().length === 0">
          Zrób zdjęcie
          <input
            class="visually-hidden"
            type="file"
            accept="image/jpeg,image/png"
            capture="environment"
            data-testid="camera"
            [disabled]="sending()"
            (change)="add($event)"
          />
        </label>
        <label class="button">
          Wybierz z galerii
          <input
            class="visually-hidden"
            type="file"
            accept="image/jpeg,image/png"
            multiple
            data-testid="gallery"
            [disabled]="sending()"
            (change)="add($event)"
          />
        </label>
      </div>
      @if (photos().length > 0) {
        <ol>
          @for (photo of photos(); track photo.previewUrl; let i = $index) {
            <li>
              <img [src]="photo.previewUrl" [alt]="'Zdjęcie ' + (i + 1)" />
              @if (i === 0) {
                <span class="badge">Główne</span>
              }
              <button
                type="button"
                [disabled]="sending()"
                (click)="remove(photo)"
                [attr.aria-label]="'Usuń zdjęcie ' + (i + 1)"
              >
                ✕
              </button>
            </li>
          }
        </ol>
        <div>
          <label for="note">Notatka dla AI <span class="muted">(opcjonalnie)</span></label>
          <textarea
            id="note"
            rows="3"
            maxlength="1000"
            [value]="note()"
            [disabled]="sending()"
            (input)="note.set($any($event.target).value)"
            placeholder="np. kurtka Zara, rozmiar M, mała plamka na rękawie"
          ></textarea>
        </div>
      }
      @if (error(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      @if (photos().length > 0) {
        <button type="submit" class="primary" [disabled]="!canSend()">
          {{ sending() ? 'Wysyłanie…' : 'Wyślij (' + photos().length + ')' }}
        </button>
      }
    </form>
  `,
  styles: `
    form {
      max-width: 640px;
      margin: 0 auto;
    }
    .pickers > * {
      flex: 1;
      min-height: 64px;
    }
    .button:focus-within {
      outline: 3px solid var(--accent);
      outline-offset: 2px;
    }
    .button:has(:disabled) {
      opacity: 0.55;
      cursor: default;
    }
    ol {
      list-style: none;
      margin: 0;
      padding: 0;
      display: grid;
      gap: 0.5rem;
      grid-template-columns: repeat(3, 1fr);
    }
    li {
      position: relative;
    }
    img {
      width: 100%;
      aspect-ratio: 1;
      object-fit: cover;
      border-radius: var(--radius);
    }
    li .badge {
      position: absolute;
      left: 0.3rem;
      bottom: 0.3rem;
    }
    li button {
      position: absolute;
      top: 0.3rem;
      right: 0.3rem;
      width: 44px;
      padding: 0;
    }
    button[type='submit'] {
      min-height: 56px;
      font-size: 1.1rem;
    }
  `,
})
export class NewItem {
  private readonly api = inject(ItemsApi);

  protected readonly photos = signal<PickedPhoto[]>([]);
  protected readonly note = signal('');
  protected readonly sending = signal(false);
  protected readonly sent = signal(false);
  protected readonly error = signal('');
  protected readonly canSend = computed(() => this.photos().length > 0 && !this.sending());

  constructor() {
    inject(DestroyRef).onDestroy(() => this.clearPhotos());
  }

  protected add(event: Event): void {
    const input = event.target as HTMLInputElement;
    const added = Array.from(input.files ?? [], (file) => ({
      file,
      previewUrl: URL.createObjectURL(file),
    }));
    // Otherwise picking the same file again would not fire a change event.
    input.value = '';
    this.photos.update((photos) => [...photos, ...added]);
    this.sent.set(false);
    this.error.set('');
  }

  protected remove(photo: PickedPhoto): void {
    URL.revokeObjectURL(photo.previewUrl);
    this.photos.update((photos) => photos.filter((other) => other !== photo));
  }

  protected send(): void {
    if (!this.canSend()) {
      return;
    }
    this.sending.set(true);
    this.error.set('');
    this.api
      .create(
        this.photos().map((photo) => photo.file),
        this.note(),
      )
      .pipe(finalize(() => this.sending.set(false)))
      .subscribe({
        next: () => {
          this.clearPhotos();
          this.note.set('');
          this.sent.set(true);
        },
        error: (error: unknown) => this.error.set(errorMessage(error)),
      });
  }

  private clearPhotos(): void {
    this.photos().forEach((photo) => URL.revokeObjectURL(photo.previewUrl));
    this.photos.set([]);
  }
}
