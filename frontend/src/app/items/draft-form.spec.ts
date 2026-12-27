import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ItemDetails, Listing } from '../core/items-api';
import { DraftForm, Review } from './draft-form';

const listing = (overrides: Partial<Listing>): Listing => ({
  marketplace: 'OLX',
  status: 'PENDING',
  url: null,
  listedAt: null,
  closedAt: null,
  closeReason: null,
  soldPrice: null,
  ...overrides,
});

const item = (overrides: Partial<ItemDetails> = {}): ItemDetails => ({
  id: '1',
  version: 3,
  status: 'READY_FOR_REVIEW',
  failureReason: null,
  note: null,
  draft: {
    title: 'Kurtka',
    description: 'Ciepła',
    condition: 'GOOD',
    packageSize: 'MEDIUM',
    attributes: { Rozmiar: 'M', Marka: 'Zara' },
    categories: { OLX: { path: ['Moda', 'Kurtki'], alternatives: [['Sport']] } },
    searchPhrases: ['kurtka zara'],
  },
  price: null,
  createdAt: '2026-01-01T10:00:00Z',
  updatedAt: '2026-01-01T10:00:00Z',
  photos: [],
  listings: [],
  wantedMarketplaces: [],
  approvedAutomatically: false,
  ...overrides,
});

describe('DraftForm', () => {
  let fixture: ComponentFixture<DraftForm>;
  let reviews: Review[];

  async function show(details: ItemDetails, suggestedPrice: number | null = null) {
    fixture = TestBed.createComponent(DraftForm);
    fixture.componentRef.setInput('item', details);
    fixture.componentRef.setInput('suggestedPrice', suggestedPrice);
    fixture.componentRef.setInput('limits', [
      { marketplace: 'OLX', titleMaxLength: 5, descriptionMaxLength: 100 },
      { marketplace: 'VINTED', titleMaxLength: 100, descriptionMaxLength: 100 },
    ]);
    reviews = [];
    fixture.componentInstance.submitted.subscribe((review) => reviews.push(review));
    await fixture.whenStable();
  }

  const element = () => fixture.nativeElement as HTMLElement;
  const field = (selector: string) => element().querySelector<HTMLInputElement>(selector)!;
  const button = (text: string) =>
    [...element().querySelectorAll('button')].find((b) => b.textContent!.includes(text))!;

  async function type(selector: string, value: string) {
    field(selector).value = value;
    field(selector).dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  it('approves an unchanged draft with the suggested price on both marketplaces', async () => {
    await show(item(), 70);

    button('Zatwierdź').click();

    expect(reviews).toEqual([
      { version: 3, draft: item().draft, price: 70, marketplaces: ['OLX', 'VINTED'] },
    ]);
  });

  it('does not replace a price the user has set or cleared', async () => {
    await show(item({ price: 50 }), 70);
    expect(field('#price').value).toBe('50');

    await type('#price', '');
    fixture.componentRef.setInput('suggestedPrice', 80);
    await fixture.whenStable();
    expect(field('#price').value).toBe('');
  });

  it('follows a new suggestion as long as nobody has decided on the price', async () => {
    await show(item(), 70);
    fixture.componentRef.setInput('suggestedPrice', 120);
    await fixture.whenStable();
    expect(field('#price').value).toBe('120');

    fixture.componentInstance.markSaved(4);
    fixture.componentRef.setInput('suggestedPrice', 90);
    await fixture.whenStable();
    expect(field('#price').value).toBe('120');
    button('Zapisz').click();
    expect(reviews[0].version).toBe(4);
  });

  it.each([
    ['marka', 'Nike'],
    ['Kolor', ''],
    ['', 'Biały'],
  ])('does not lose attribute "%s: %s" silently', async (label, value) => {
    await show(item(), 70);
    button('Dodaj cechę').click();
    await fixture.whenStable();
    await type('[aria-label="Nazwa cechy 3"]', label);
    await type('[aria-label="Wartość cechy 3"]', value);

    button('Zapisz').click();
    await fixture.whenStable();

    expect(reviews).toEqual([]);
    expect(element().textContent).toContain('Każda cecha musi mieć nazwę i wartość');
  });

  it('saves without a price but does not approve', async () => {
    await show(item());

    button('Zatwierdź').click();
    await fixture.whenStable();
    expect(reviews).toEqual([]);
    expect(element().textContent).toContain('Podaj cenę');

    button('Zapisz').click();
    expect(reviews).toEqual([{ version: 3, draft: item().draft, price: null }]);
  });

  it.each(['0', '-1', '10.999'])('rejects price %s', async (price) => {
    await show(item());
    await type('#price', price);

    button('Zapisz').click();

    expect(reviews).toEqual([]);
  });

  it('keeps a replaced category among the alternatives', async () => {
    await show(item(), 70);
    await type('#category-OLX', ' Moda >Płaszcze > ');

    button('Zapisz').click();

    expect(reviews[0].draft.categories).toEqual({
      OLX: { path: ['Moda', 'Płaszcze'], alternatives: [['Moda', 'Kurtki'], ['Sport']] },
    });
  });

  it('warns about limits of selected marketplaces only', async () => {
    await show(item(), 70);
    expect(element().textContent).toContain('Tytuł jest za długi na OLX (maks. 5)');

    field('input[type=checkbox]').click();
    await fixture.whenStable();

    expect(element().textContent).not.toContain('za długi');
  });

  it('does not let a published marketplace be dropped', async () => {
    await show(
      item({ price: 50, listings: [listing({ status: 'ACTIVE', url: 'https://www.olx.pl/1' })] }),
    );
    const [olx, vinted] = element().querySelectorAll<HTMLInputElement>('input[type=checkbox]');
    expect([olx.checked, olx.disabled]).toEqual([true, true]);
    expect([vinted.checked, vinted.disabled]).toEqual([false, false]);

    button('Zatwierdź').click();

    expect(reviews[0].marketplaces).toEqual(['OLX']);
  });
});
