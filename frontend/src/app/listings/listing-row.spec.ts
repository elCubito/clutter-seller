import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ListingAction, ListingEntry } from '../core/listings-api';
import { ListingRow } from './listing-row';

const entry = (overrides: Partial<ListingEntry> = {}): ListingEntry => ({
  itemId: '1',
  itemStatus: 'LISTED',
  title: 'Kurtka',
  price: 70,
  mainPhotoId: null,
  marketplace: 'OLX',
  view: 'ACTIVE',
  url: 'https://www.olx.pl/1',
  listedAt: '2026-11-01T10:00:00Z',
  days: 3,
  expiry: null,
  closedAt: null,
  closeReason: null,
  soldPrice: null,
  ...overrides,
});

describe('ListingRow', () => {
  let fixture: ComponentFixture<ListingRow>;
  let recorded: ListingAction[];

  async function show(listing: ListingEntry) {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    fixture = TestBed.createComponent(ListingRow);
    fixture.componentRef.setInput('listing', listing);
    recorded = [];
    fixture.componentInstance.recorded.subscribe((action) => recorded.push(action));
    await fixture.whenStable();
  }

  const element = () => fixture.nativeElement as HTMLElement;
  const buttons = () =>
    [...element().querySelectorAll('button')].map((button) => button.textContent!.trim());
  async function click(text: string) {
    [...element().querySelectorAll('button')]
      .find((button) => button.textContent!.trim() === text)!
      .click();
    await fixture.whenStable();
  }

  const closed = { view: 'CLOSED', closedAt: '2026-11-04T10:00:00Z' } as const;

  it.each([
    [entry(), ['Sprzedane', 'Zamknij', 'Edytuj link']],
    [entry({ view: 'TO_CLOSE', itemStatus: 'SOLD' }), ['Zamknięte na OLX', 'Edytuj link']],
    [entry({ ...closed, closeReason: 'SOLD', itemStatus: 'SOLD' }), ['Cofnij sprzedaż']],
    [entry({ ...closed, closeReason: 'EXPIRED', itemStatus: 'ARCHIVED' }), ['Wznów']],
    [entry({ ...closed, closeReason: 'WITHDRAWN', itemStatus: 'SOLD' }), []],
    [entry({ itemStatus: 'READY_FOR_REVIEW' }), []],
  ])('offers only what is possible %#', async (listing, expected) => {
    await show(listing);

    expect(buttons()).toEqual(expected);
  });

  it('records a sale with or without a price', async () => {
    await show(entry());
    await click('Sprzedane');
    const price = element().querySelector('input')!;
    expect(price.value).toBe('70');

    await click('Zapisz sprzedaż');
    price.value = '';
    await click('Zapisz sprzedaż');

    expect(recorded).toEqual([
      { type: 'sale', price: 70 },
      { type: 'sale', price: null },
    ]);
  });

  it('marks a listing that is about to expire', async () => {
    await show(entry({ expiry: 'SOON' }));

    expect(element().textContent).toContain('Wkrótce wygasa');
  });
});
