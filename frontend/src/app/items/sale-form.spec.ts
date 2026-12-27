import { TestBed } from '@angular/core/testing';
import { Listing, ListingStatus, Marketplace } from '../core/items-api';
import { Sale, SaleForm } from './sale-form';

const listing = (marketplace: Marketplace, status: ListingStatus) =>
  ({ marketplace, status }) as Listing;

describe('SaleForm', () => {
  async function render(...listings: Listing[]) {
    const fixture = TestBed.createComponent(SaleForm);
    fixture.componentRef.setInput('listings', listings);
    fixture.componentRef.setInput('price', 80);
    const sold: Sale[] = [];
    fixture.componentInstance.sold.subscribe((sale) => sold.push(sale));
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    return {
      fixture,
      sold,
      select: element.querySelector('select')!,
      price: element.querySelector('input')!,
      button: element.querySelector('button')!,
    };
  }

  it('offers only places where the item is listed and chooses the only one', async () => {
    const { select, price, button, sold } = await render(
      listing('OLX', 'ACTIVE'),
      listing('VINTED', 'PENDING'),
    );
    expect([...select.options].map(({ value }) => value)).toEqual(['', 'OLX']);
    expect(select.value).toBe('OLX');
    expect(price.value).toBe('80');

    price.value = '65.5';
    button.click();
    price.value = '';
    button.click();

    expect(sold).toEqual([
      { marketplace: 'OLX', price: 65.5 },
      { marketplace: 'OLX', price: null },
    ]);
  });

  it('makes the user choose between several places', async () => {
    const { fixture, select, button, sold } = await render(
      listing('OLX', 'ACTIVE'),
      listing('VINTED', 'ACTIVE'),
    );
    expect(button.disabled).toBe(true);

    select.value = 'VINTED';
    select.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    button.click();

    expect(sold).toEqual([{ marketplace: 'VINTED', price: 80 }]);
  });
});
