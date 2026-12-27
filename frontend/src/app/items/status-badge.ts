import { Component, computed, input } from '@angular/core';
import { ItemStatus } from '../core/items-api';

const LABELS: Record<ItemStatus, { text: string; kind: string }> = {
  NEW: { text: 'Nowy', kind: 'neutral' },
  PROCESSING: { text: 'AI pracuje…', kind: 'warn' },
  READY_FOR_REVIEW: { text: 'Do sprawdzenia', kind: '' },
  GENERATION_FAILED: { text: 'Błąd AI', kind: 'error' },
  APPROVED: { text: 'Do wystawienia', kind: '' },
  LISTED: { text: 'Wystawione', kind: '' },
  SOLD: { text: 'Sprzedane', kind: 'neutral' },
  ARCHIVED: { text: 'Zakończone', kind: 'neutral' },
};

@Component({
  selector: 'app-status-badge',
  template: `<span class="badge {{ label().kind }}">{{ label().text }}</span>`,
})
export class StatusBadge {
  readonly status = input.required<ItemStatus>();
  protected readonly label = computed(() => LABELS[this.status()]);
}
