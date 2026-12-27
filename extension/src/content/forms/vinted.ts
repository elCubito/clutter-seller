import type { FormLabels } from './form';

/**
 * Form of Vinted.
 *
 * NOT VERIFIED: the labels are assumptions until a saved copy of the real form is added to the tests (Stage 8 of
 * docs/PLAN.md). Fields that are not found end up in the report as "enter by hand".
 */
export const VINTED_FORM: FormLabels = {
  title: ['Tytuł'],
  description: ['Opis'],
  price: ['Cena'],
  condition: ['Stan'],
  packageSize: ['Rozmiar paczki'],
};
