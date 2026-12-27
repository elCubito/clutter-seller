import { KeyValuePipe } from '@angular/common';
import { Component, computed, input } from '@angular/core';
import { Draft } from '../core/items-api';
import { CONDITION_LABELS, MARKETPLACE_LABELS, MARKETPLACES, PACKAGE_LABELS } from '../core/labels';

/** Read-only view of a draft. */
@Component({
  selector: 'app-draft-view',
  imports: [KeyValuePipe],
  template: `
    <section class="card">
      <h2>Opis</h2>
      <p class="description">{{ draft().description }}</p>
      <dl>
        <dt>Stan</dt>
        <dd>{{ conditions[draft().condition] }}</dd>
        <dt>Paczka</dt>
        <dd>{{ packages[draft().packageSize] }}</dd>
        @for (attribute of draft().attributes | keyvalue: null; track attribute.key) {
          <dt>{{ attribute.key }}</dt>
          <dd>{{ attribute.value }}</dd>
        }
        @for (category of categories(); track category.label) {
          <dt>Kategoria {{ category.label }}</dt>
          <dd>
            {{ category.path }}
            @for (alternative of category.alternatives; track $index) {
              <br /><span class="muted">albo: {{ alternative }}</span>
            }
          </dd>
        }
      </dl>
    </section>
  `,
  styles: `
    .description {
      white-space: pre-line;
      overflow-wrap: anywhere;
      margin-top: 0;
    }
    dl {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 0.35rem 1rem;
      margin: 0;
    }
    dt {
      color: var(--muted);
    }
    dd {
      margin: 0;
      overflow-wrap: anywhere;
    }
  `,
})
export class DraftView {
  readonly draft = input.required<Draft>();

  protected readonly conditions = CONDITION_LABELS;
  protected readonly packages = PACKAGE_LABELS;
  protected readonly categories = computed(() =>
    MARKETPLACES.flatMap((marketplace) => {
      const suggestion = this.draft().categories[marketplace];
      return suggestion
        ? {
            label: MARKETPLACE_LABELS[marketplace],
            path: suggestion.path.join(' › '),
            alternatives: suggestion.alternatives.map((path) => path.join(' › ')),
          }
        : [];
    }),
  );
}
