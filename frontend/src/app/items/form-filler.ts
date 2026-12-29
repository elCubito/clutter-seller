import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { finalize, Observable } from 'rxjs';
import { autoReload } from '../core/auto-reload';
import { errorMessage } from '../core/error-message';
import { isUnfinished } from '../core/forms-api';
import { ItemsApi, Marketplace } from '../core/items-api';
import { FORM_FAILURES, MARKETPLACE_LABELS, REPEAT_QUESTION } from '../core/labels';

/** Has the form of a marketplace filled in and published in Chrome and shows how it went. */
@Component({
  selector: 'app-form-filler',
  imports: [NgTemplateOutlet, RouterLink],
  template: `
    @if (state(); as state) {
      @if (state.supported) {
        @switch (state.status) {
          @case ('QUEUED') {
            <p class="notice" role="status">
              @if (state.paused) {
                Formularz czeka, bo kolejka jest wstrzymana. Wznowisz ją w
                <a routerLink="/forms">Formularzach</a>.
              } @else {
                Formularz czeka w kolejce. Wypełni się i opublikuje sam.
              }
            </p>
            <button type="button" [disabled]="busy()" (click)="stop()">Usuń z kolejki</button>
          }
          @case ('RUNNING') {
            <p class="notice" role="status">
              Wypełniam i publikuję formularz {{ name() }} w Chrome na komputerze. Trwa to zwykle
              kilka minut. Nie zamykaj karty i nic w niej nie klikaj.
            </p>
            <button type="button" [disabled]="busy()" (click)="stop()">Zatrzymaj</button>
          }
          @case ('STOPPED') {
            <p class="notice" role="status">
              Wypełnianie zatrzymane. Sprawdź kartę w Chrome: formularz może być wypełniony
              częściowo albo już opublikowany.
            </p>
          }
          @case ('PUBLISHED') {
            <div class="notice" role="status">
              <p>
                <strong>Ogłoszenie zostało wysłane</strong>, ale brakuje linku do niego. Znajdź je
                na {{ name() }} i wklej link tutaj.
              </p>
              <ng-container [ngTemplateOutlet]="remarks" />
            </div>
          }
          @case ('FILLED') {
            <div class="notice" role="status">
              <p>
                <strong>Formularz jest wypełniony, ale nieopublikowany.</strong> Dokończ go w karcie
                {{ name() }} w Chrome, a potem wklej tu link.
              </p>
              <ng-container [ngTemplateOutlet]="remarks" />
            </div>
          }
          @case ('OUTDATED') {
            <p class="notice error" role="alert">
              Dane przedmiotu zmieniły się po wypełnieniu formularza. Zamknij jego kartę w Chrome i
              wypełnij go jeszcze raz.
            </p>
          }
          @case ('LOGIN_REQUIRED') {
            <p class="notice error" role="alert">
              {{ name() }} prosi o zalogowanie lub potwierdzenie, że jesteś człowiekiem. Zrób to w
              Chrome i spróbuj ponownie.
            </p>
          }
          @case ('FAILED') {
            <div class="notice error" role="alert">
              <p>
                {{
                  state.failureReason
                    ? failures[state.failureReason]
                    : 'Nie udało się wypełnić formularza. Sprawdź kartę w Chrome.'
                }}
              </p>
              <ng-container [ngTemplateOutlet]="remarks" />
            </div>
          }
        }
        <ng-template #remarks>
          @if (state.toCheck.length > 0) {
            <ul>
              @for (remark of state.toCheck; track $index) {
                <li>{{ remark }}</li>
              }
            </ul>
          }
        </ng-template>
        @if (!isUnfinished(state.status)) {
          <button
            type="button"
            [class.primary]="!state.status"
            [disabled]="busy()"
            (click)="start()"
          >
            {{ state.status ? 'Wypełnij jeszcze raz' : 'Wystaw na ' + name() }}
          </button>
        }
      }
    }
    @if (error() || filling.error()) {
      <p class="notice error" role="alert">{{ error() || errorMessage(filling.error()) }}</p>
    }
  `,
  styles: `
    :host {
      display: block;
      margin-top: 0.5rem;
    }
    .notice p {
      margin: 0 0 0.4rem;
    }
    ul {
      margin: 0;
      padding-left: 1.2rem;
    }
  `,
})
export class FormFiller {
  private readonly api = inject(ItemsApi);

  readonly itemId = input.required<string>();
  readonly marketplace = input.required<Marketplace>();
  /** The item is published and its link is recorded. */
  readonly listed = output();

  protected readonly filling = this.api.formFilling(this.itemId, this.marketplace);
  /** Reading the value of a failed resource throws. */
  protected readonly state = computed(() =>
    this.filling.hasValue() ? this.filling.value() : null,
  );
  protected readonly name = computed(() => MARKETPLACE_LABELS[this.marketplace()]);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly isUnfinished = isUnfinished;
  protected readonly failures = FORM_FAILURES;
  protected readonly errorMessage = errorMessage;

  constructor() {
    autoReload(this.filling, ({ status }) => (isUnfinished(status) ? 2_000 : null));
    effect(() => {
      if (this.state()?.url) {
        this.listed.emit();
      }
    });
  }

  protected start(): void {
    const status = this.state()?.status;
    const repeat = !!status && status !== 'LOGIN_REQUIRED';
    if (!repeat || confirm(REPEAT_QUESTION)) {
      this.run(this.api.fillForm(this.itemId(), this.marketplace(), repeat));
    }
  }

  protected stop(): void {
    this.run(this.api.stopFillingForm(this.itemId(), this.marketplace()));
  }

  private run(request: Observable<void>): void {
    this.busy.set(true);
    this.error.set('');
    request.pipe(finalize(() => this.busy.set(false))).subscribe({
      next: () => this.filling.reload(),
      error: (error: unknown) => {
        this.error.set(errorMessage(error));
        // What was shown may be out of date.
        this.filling.reload();
      },
    });
  }
}
