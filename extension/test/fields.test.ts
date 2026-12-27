import { beforeEach, expect, it } from 'vitest';
import { findByExactLabel, findByLabel } from '../src/content/fields';

const id = (labels: string[]) => findByLabel(document, labels)?.id ?? null;

beforeEach(() => {
  document.body.innerHTML = '';
});

it('finds a control by every kind of name', () => {
  document.body.innerHTML = `
    <label for="a">Tytuł ogłoszenia<span>*</span></label><input id="a">
    <label>Opis: <textarea id="b"></textarea></label>
    <span id="t1">Stan</span><select id="c" aria-labelledby="t1"></select>
    <input id="d" aria-label="Cena">
    <input id="e" placeholder="Marka">`;

  expect(id(['tytuł ogłoszenia'])).toBe('a');
  expect(id(['Opis'])).toBe('b');
  expect(id(['Stan'])).toBe('c');
  expect(id(['Cena'])).toBe('d');
  expect(id(['Marka'])).toBe('e');
});

it('prefers an exact label to one that only starts the same', () => {
  document.body.innerHTML = `
    <label for="a">Cena wysyłki</label><input id="a">
    <label for="b">Cena</label><input id="b">`;

  expect(id(['Cena'])).toBe('b');
});

it('takes a longer label when there is no exact one, but never part of a word', () => {
  document.body.innerHTML = `
    <label for="a">Stanowisko</label><input id="a">
    <label for="b">Stan przedmiotu</label><input id="b">`;

  expect(id(['Stan'])).toBe('b');
});

it('skips controls that cannot be filled in', () => {
  document.body.innerHTML = `
    <input type="hidden" aria-label="Tytuł"><input disabled aria-label="Tytuł">`;

  expect(id(['Tytuł'])).toBeNull();
});

it('can insist on the whole label', () => {
  document.body.innerHTML = '<input aria-label="Cena wysyłki">';

  expect(findByExactLabel(document, ['Cena'])).toBeNull();
});
