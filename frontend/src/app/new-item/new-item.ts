import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { finalize } from 'rxjs';
import { errorMessage } from '../core/error-message';
import { FormsApi } from '../core/forms-api';
import { ItemsApi, Marketplace } from '../core/items-api';
import { MARKETPLACE_LABELS, MARKETPLACES } from '../core/labels';

const DECLINED_KEY = 'marketplaces-without-form';

function readDeclined(): Marketplace[] {
  try {
    const stored: unknown = JSON.parse(localStorage.getItem(DECLINED_KEY) ?? '[]');
    return MARKETPLACES.filter(
      (marketplace) => Array.isArray(stored) && stored.includes(marketplace),
    );
  } catch {
    return [];
  }
}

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
      @if (photos().length > 0 && supported().length > 0) {
        <fieldset [disabled]="sending()">
          <legend>Od razu wystaw</legend>
          <div class="row">
            @for (marketplace of supported(); track marketplace) {
              <label class="row">
                <input
                  type="checkbox"
                  [checked]="isChosen(marketplace)"
                  (change)="choose(marketplace, $any($event.target).checked)"
                />
                {{ labels[marketplace] }}
              </label>
            }
          </div>
          <p class="muted">
            Opis i cenę ustali AI, a Claude opublikuje ogłoszenia w Chrome na komputerze, bez
            pytania. Poprawisz je potem w serwisie. Bez zaznaczenia najpierw przejrzysz opis w
            aplikacji.
          </p>
        </fieldset>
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
    fieldset {
      border: 1px solid var(--line);
      border-radius: var(--radius);
      padding: 0.5rem 1rem;
    }
    fieldset label {
      min-height: 44px;
      margin-right: 1rem;
    }
    fieldset p {
      margin: 0.25rem 0;
      font-size: 0.9rem;
    }
    legend {
      font-weight: 600;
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
  private readonly forms = inject(FormsApi).overview();

  /** Empty where the application cannot use Chrome, for example on a NAS. */
  protected readonly supported = computed(() =>
    this.forms.hasValue() ? this.forms.value().supported : [],
  );
  /** Remembered on this device, because the choice is usually the same. */
  private readonly declined = signal<Marketplace[]>(readDeclined());
  protected readonly labels = MARKETPLACE_LABELS;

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

  protected isChosen(marketplace: Marketplace): boolean {
    return !this.declined().includes(marketplace);
  }

  protected choose(marketplace: Marketplace, chosen: boolean): void {
    this.declined.update((declined) => [
      ...declined.filter((other) => other !== marketplace),
      ...(chosen ? [] : [marketplace]),
    ]);
    localStorage.setItem(DECLINED_KEY, JSON.stringify(this.declined()));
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
        this.supported().filter((marketplace) => this.isChosen(marketplace)),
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
