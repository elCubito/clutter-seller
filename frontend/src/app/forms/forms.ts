import { CurrencyPipe } from '@angular/common';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { finalize, Observable } from 'rxjs';
import { autoReload } from '../core/auto-reload';
import { errorMessage } from '../core/error-message';
import { FormEntry, FormOverview, FormsApi, isUnfinished, PauseReason } from '../core/forms-api';
import { FormStatus, ItemsApi, thumbnailUrl } from '../core/items-api';
import { FORM_FAILURES, MARKETPLACE_LABELS, REPEAT_QUESTION } from '../core/labels';

const PAUSES: Record<PauseReason, string> = {
  OWNER: 'Kolejka jest zatrzymana.',
  RESTART: 'Aplikacja została uruchomiona ponownie, a część formularzy jeszcze czeka.',
  RATE_LIMITED: 'Skończył się limit subskrypcji Claude. Gdy się odnowi, wznów kolejkę.',
  LOGIN_REQUIRED:
    'Serwis prosi o zalogowanie lub potwierdzenie, że jesteś człowiekiem. Zrób to w Chrome na komputerze i wznów kolejkę.',
  UNAVAILABLE:
    'Claude nie może użyć Chrome. Sprawdź na komputerze, czy Chrome jest otwarty z włączoną wtyczką Claude, i wznów kolejkę.',
};

const STATUSES: Record<FormStatus, { text: string; kind: string }> = {
  QUEUED: { text: 'W kolejce', kind: 'neutral' },
  RUNNING: { text: 'Wystawia się…', kind: 'warn' },
  PUBLISHED: { text: 'Opublikowany', kind: '' },
  FILLED: { text: 'Nieopublikowany', kind: 'error' },
  LOGIN_REQUIRED: { text: 'Trzeba się zalogować', kind: 'error' },
  FAILED: { text: 'Nie udało się', kind: 'error' },
  STOPPED: { text: 'Zatrzymany', kind: 'neutral' },
  OUTDATED: { text: 'Nieaktualny', kind: 'error' },
};

/** Forms published by Claude, with remarks about them, those that need the user, and those still waiting. */
@Component({
  selector: 'app-forms',
  imports: [CurrencyPipe, RouterLink],
  template: `
    <div class="stack">
      <h1>Formularze</h1>
      @if (overview.error(); as error) {
        <p class="notice error" role="alert">{{ errorMessage(error) }}</p>
      }
      @if (shown(); as current) {
        @if (current.supported.length === 0) {
          <p class="notice">
            Formularze wypełniają się tylko wtedy, gdy aplikacja działa na komputerze z Chrome.
          </p>
        }
        <div class="notice row spread" [class.warn]="current.pause" role="status">
          <span>{{ summary() }}</span>
          @if (current.pause) {
            <button type="button" class="primary" [disabled]="busy()" (click)="resume()">
              Wznów kolejkę
            </button>
          } @else if (unfinished() > 0 || current.preparing > 0) {
            <button type="button" [disabled]="busy()" (click)="pause()">Zatrzymaj kolejkę</button>
          }
        </div>
        @if (actionError(); as message) {
          <p class="notice error" role="alert">{{ message }}</p>
        }

        @if (current.toDecide.length > 0) {
          <section class="card">
            <h2>Potrzebna Twoja decyzja</h2>
            <p class="muted">Brakuje ceny albo opisu, więc formularze same nie ruszą.</p>
            <ul class="plain">
              @for (item of current.toDecide; track item.itemId) {
                <li>
                  <a [routerLink]="['/items', item.itemId]">
                    {{ item.title || item.note || 'Przedmiot bez opisu' }}
                  </a>
                </li>
              }
            </ul>
          </section>
        }

        <ul class="stack plain">
          @for (form of current.forms; track key(form)) {
            @let name = labels[form.marketplace];
            <li>
              <article class="card" [attr.aria-label]="form.title + ', ' + name">
                <div class="head">
                  <img [src]="thumbnailUrl(form.itemId, form.mainPhotoId)" alt="" loading="lazy" />
                  <div>
                    <a [routerLink]="['/items', form.itemId]">{{ form.title }}</a>
                    <div class="row">
                      <strong>{{ name }}</strong>
                      <span>{{ form.price | currency: 'PLN' : 'symbol-narrow' : '1.0-2' }}</span>
                      <span class="badge {{ statuses[form.status].kind }}">
                        {{ statuses[form.status].text }}
                      </span>
                    </div>
                  </div>
                </div>
                @if (form.status === 'FAILED') {
                  <p>
                    {{
                      form.failureReason
                        ? failures[form.failureReason]
                        : 'Sprawdź kartę w Chrome na komputerze.'
                    }}
                  </p>
                }
                @if (form.unwanted) {
                  <p>
                    Ten przedmiot nie jest już do wystawienia na {{ name }}, ale ogłoszenie mogło
                    tam zostać dodane. Sprawdź to i w razie potrzeby zakończ je w serwisie.
                  </p>
                } @else if (form.status === 'PUBLISHED' && !form.url) {
                  <p>
                    Nie udało się odczytać linku. Znajdź ogłoszenie na {{ name }} i wklej go tutaj.
                  </p>
                }
                @if (form.status === 'FILLED' && !form.unwanted) {
                  <p>Dokończ go w karcie Chrome na komputerze, a potem wklej link.</p>
                }
                @if (!form.unwanted && (form.status === 'OUTDATED' || form.status === 'STOPPED')) {
                  <p>Sprawdź jego kartę w Chrome i zamknij ją, zanim wypełnisz go jeszcze raz.</p>
                }
                @if (form.toCheck.length > 0) {
                  <ul>
                    @for (remark of form.toCheck; track $index) {
                      <li>{{ remark }}</li>
                    }
                  </ul>
                }
                @if (form.url; as url) {
                  <div class="row">
                    <a [href]="url" target="_blank" rel="noopener noreferrer">
                      Otwórz na {{ name }} ↗
                    </a>
                    <button type="button" [disabled]="busy()" (click)="stop(form)">
                      Sprawdzone
                    </button>
                  </div>
                } @else if (form.unwanted) {
                  <button type="button" [disabled]="busy()" (click)="stop(form)">Sprawdzone</button>
                } @else if (form.status !== 'QUEUED' && form.status !== 'RUNNING') {
                  <form class="row" (submit)="$event.preventDefault(); publish(form, link.value)">
                    <input
                      #link
                      type="url"
                      required
                      [attr.aria-label]="'Link do ogłoszenia: ' + form.title + ', ' + name"
                      placeholder="Po publikacji wklej tu link"
                    />
                    <button type="submit" [disabled]="busy()">Oznacz jako wystawione</button>
                    <button type="button" [disabled]="busy()" (click)="fill(form)">
                      Wypełnij jeszcze raz
                    </button>
                    <button type="button" [disabled]="busy()" (click)="drop(form)">
                      Nie wystawiam na {{ name }}
                    </button>
                  </form>
                } @else {
                  <button type="button" [disabled]="busy()" (click)="stop(form)">
                    {{ form.status === 'RUNNING' ? 'Zatrzymaj' : 'Usuń z kolejki' }}
                  </button>
                }
              </article>
            </li>
          }
        </ul>
      } @else if (!overview.error()) {
        <p role="status">Wczytuję…</p>
      }
    </div>
  `,
  styles: `
    .plain {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    article {
      display: grid;
      gap: 0.6rem;
      justify-items: start;
    }
    article p,
    article ul {
      margin: 0;
    }
    .head {
      display: flex;
      gap: 0.8rem;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    img {
      width: 64px;
      height: 64px;
      flex: none;
      object-fit: cover;
      border-radius: 6px;
    }
    form {
      width: 100%;
    }
    input {
      flex: 1 1 240px;
      width: auto;
    }
  `,
})
export class Forms {
  private readonly api = inject(FormsApi);
  private readonly items = inject(ItemsApi);

  protected readonly overview = this.api.overview();
  /** The last loaded state, kept when a reload fails, so that links typed in survive. */
  protected readonly shown = linkedSignal<FormOverview | undefined, FormOverview | undefined>({
    source: () => (this.overview.hasValue() ? this.overview.value() : undefined),
    computation: (loaded, previous) => loaded ?? previous?.value,
  });
  protected readonly unfinished = computed(
    () => this.shown()?.forms.filter(({ status }) => isUnfinished(status)).length ?? 0,
  );
  protected readonly summary = computed(() => {
    const { pause, preparing, forms } = this.shown()!;
    const published = forms.filter(({ status }) => status === 'PUBLISHED').length;
    const counts = [
      published && `do sprawdzenia: ${published}`,
      this.unfinished() && `w kolejce: ${this.unfinished()}`,
      preparing && `AI przygotowuje przedmioty: ${preparing}`,
    ].filter(Boolean);
    const state = counts.length > 0 ? `Formularze – ${counts.join(', ')}.` : 'Nic nie czeka.';
    return pause ? `${PAUSES[pause]} ${counts.length > 0 ? state : ''}` : state;
  });
  protected readonly busy = signal(false);
  protected readonly actionError = signal('');

  protected readonly statuses = STATUSES;
  protected readonly labels = MARKETPLACE_LABELS;
  protected readonly failures = FORM_FAILURES;
  protected readonly errorMessage = errorMessage;
  protected readonly thumbnailUrl = thumbnailUrl;
  protected readonly key = ({ itemId, marketplace }: FormEntry) => `${itemId} ${marketplace}`;

  constructor() {
    // Slowly also when nothing is going on: items can be sent from the phone at any time.
    autoReload(this.overview, ({ pause, forms }) =>
      !pause && forms.some(({ status }) => isUnfinished(status)) ? 3_000 : 10_000,
    );
  }

  protected pause(): void {
    this.run(this.api.pause());
  }

  protected resume(): void {
    this.run(this.api.resume());
  }

  protected fill({ itemId, marketplace, status }: FormEntry): void {
    const repeat = status !== 'LOGIN_REQUIRED';
    if (!repeat || confirm(REPEAT_QUESTION)) {
      this.run(this.items.fillForm(itemId, marketplace, repeat));
    }
  }

  protected drop({ itemId, marketplace }: FormEntry): void {
    this.run(this.items.dropMarketplace(itemId, marketplace));
  }

  protected stop({ itemId, marketplace }: FormEntry): void {
    this.run(this.items.stopFillingForm(itemId, marketplace));
  }

  protected publish({ itemId, marketplace }: FormEntry, link: string): void {
    this.run(this.items.publish(itemId, marketplace, link));
  }

  private run(request: Observable<void>): void {
    this.busy.set(true);
    this.actionError.set('');
    request.pipe(finalize(() => this.busy.set(false))).subscribe({
      next: () => this.overview.reload(),
      error: (error: unknown) => this.actionError.set(errorMessage(error)),
    });
  }
}
