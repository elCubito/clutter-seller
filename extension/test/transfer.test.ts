import { beforeEach, expect, it, vi } from 'vitest';
import { FormFiller } from '../src/content/transfer';
import type { TransferData } from '../src/payload';

const data = (overrides: Partial<TransferData> = {}): TransferData => ({
  itemId: '1',
  marketplace: 'VINTED',
  title: 'Kurtka <b>zimowa</b>',
  description: 'Ciepła.\nMała plamka',
  price: 70.5,
  condition: 'Dobry',
  packageSize: 'Mała',
  attributes: [
    { label: 'Marka', value: 'Zara' },
    { label: 'Kolor', value: 'Fuksja' },
  ],
  categoryPath: ['Moda', 'Kurtki'],
  categoryAlternatives: [],
  photos: [],
  ...overrides,
});

const field = (id: string) => document.getElementById(id) as HTMLInputElement;
let filler: FormFiller;

const statuses = (transferred = data()) =>
  Object.fromEntries(
    filler.transfer(transferred).fields.map(({ label, status }) => [label, status]),
  );

beforeEach(() => {
  filler = new FormFiller(document);
  document.body.innerHTML = `
    <form>
      <input id="title" aria-label="Tytuł" maxlength="30">
      <textarea id="description" aria-label="Opis"></textarea>
      <input id="price" aria-label="Cena" type="number" step="0.01">
      <select id="condition" aria-label="Stan"><option value="1">Nowy</option><option value="2">Dobry</option></select>
      <select id="package" aria-label="Rozmiar paczki"><option>Mała</option></select>
      <input id="brand" aria-label="Marka">
      <select id="color" aria-label="Kolor"><option>Czerwony</option></select>
      <button>Dodaj</button>
    </form>`;
});

it('fills in what it can and reports the rest', () => {
  expect(statuses()).toEqual({
    Tytuł: 'filled',
    Opis: 'filled',
    Cena: 'filled',
    Kategoria: 'manual',
    Stan: 'filled',
    Paczka: 'filled',
    Marka: 'filled',
    Kolor: 'manual',
    Zdjęcia: 'filled',
  });
  expect(field('title').value).toBe('Kurtka <b>zimowa</b>');
  expect(field('description').value).toBe('Ciepła.\nMała plamka');
  expect(field('price').value).toBe('70.50');
  expect(field('condition').value).toBe('2');
  expect(field('color').value).toBe('Czerwony');
});

it('never submits the form or clicks its buttons', () => {
  const action = vi.fn((event: Event) => event.preventDefault());
  document.querySelector('form')!.addEventListener('submit', action);
  document.querySelector('button')!.addEventListener('click', action);

  filler.transfer(data());

  expect(action).not.toHaveBeenCalled();
});

it('does not cut a text that is too long for the field', () => {
  expect(statuses(data({ title: 'x'.repeat(31) }))['Tytuł']).toBe('manual');
  expect(field('title').value).toBe('');
});

it('does not put the size of clothes into the size of the parcel', () => {
  const result = statuses(data({ attributes: [{ label: 'Rozmiar', value: 'Mała' }] }));

  expect(result['Rozmiar']).toBe('manual');
});

it('keeps corrections when transferred again', () => {
  filler.transfer(data());
  field('title').value = 'Poprawiony';

  expect(statuses()['Tytuł']).toBe('filled');
  expect(field('title').value).toBe('Poprawiony');
});

it('starts anew when the form has been opened again', () => {
  filler.transfer(data());
  document.body.innerHTML = '<input id="title" aria-label="Tytuł"><input aria-label="Opis">';

  filler.transfer(data());

  expect(field('title').value).toBe('Kurtka <b>zimowa</b>');
});

it('touches nothing on a page without the form', () => {
  document.body.innerHTML = '<input id="title" aria-label="Tytuł">';

  expect(filler.transfer(data())).toEqual({ problem: 'NOT_THE_FORM', fields: [] });
  expect(field('title').value).toBe('');
});

it('does not mix two items in one form', () => {
  filler.transfer(data());

  expect(filler.transfer(data({ itemId: '2', title: 'Inny' }))).toEqual({
    problem: 'OTHER_ITEM',
    fields: [],
  });
  expect(field('title').value).toBe('Kurtka <b>zimowa</b>');
});

it('fills in a field again when the form has replaced it', () => {
  filler.transfer(data());
  field('brand').outerHTML = '<input id="brand" aria-label="Marka">';

  expect(statuses()['Marka']).toBe('filled');
  expect(field('brand').value).toBe('Zara');

  field('brand').remove();
  expect(statuses()['Marka']).toBe('manual');
});

it('passes on a value changed in the app', () => {
  filler.transfer(data());

  expect(statuses(data({ price: 60 }))['Cena']).toBe('filled');
  expect(field('price').value).toBe('60');
});

it.each(['role="combobox"', 'aria-autocomplete="list"', 'aria-haspopup="listbox"', 'list="x"'])(
  'leaves a dropdown with %s to the user',
  (attribute) => {
    field('brand').outerHTML = `<input id="brand" aria-label="Marka" ${attribute}>`;

    expect(statuses()['Marka']).toBe('manual');
    expect(field('brand').value).toBe('');
  },
);
