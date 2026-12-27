import type { FormLabels } from './form';

/**
 * Form of OLX.
 *
 * NOT VERIFIED: the labels are assumptions until a saved copy of the real form is added to the tests (Stage 7 of
 * docs/PLAN.md). Fields that are not found end up in the report as "enter by hand".
 */
export const OLX_FORM: FormLabels = {
  title: ['Tytuł ogłoszenia', 'Tytuł'],
  description: ['Opis'],
  price: ['Cena'],
  condition: ['Stan'],
  packageSize: ['Rozmiar paczki', 'Gabaryt'],
};
