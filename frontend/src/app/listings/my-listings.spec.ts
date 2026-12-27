import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ListingEntry, ListingOverview } from '../core/listings-api';
import { MyListings } from './my-listings';

const soldElsewhere: ListingEntry = {
  itemId: '1',
  itemStatus: 'SOLD',
  title: 'Kurtka',
  price: 70,
  mainPhotoId: null,
  marketplace: 'VINTED',
  view: 'TO_CLOSE',
  url: 'https://www.vinted.pl/1',
  listedAt: '2026-11-01T10:00:00Z',
  days: 3,
  expiry: null,
  closedAt: null,
  closeReason: null,
  soldPrice: null,
};

const overview = (toClose: ListingEntry[]): ListingOverview => ({
  counts: { ACTIVE: 0, TO_CLOSE: toClose.length, CLOSED: 1 },
  listings: toClose,
});

describe('MyListings', () => {
  it('shows the state after an action even if the tab was changed in the meantime', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(MyListings);
    const http = TestBed.inject(HttpTestingController);
    const click = (text: string) =>
      [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')]
        .find((button) => button.textContent!.includes(text))!
        .click();
    const isOverview = ({ url }: { url: string }) => url === '/api/listings';
    fixture.detectChanges();
    http.expectOne(isOverview).flush(overview([soldElsewhere]));
    await fixture.whenStable();

    click('Zamknięte na Vinted');
    click('Do zamknięcia');
    fixture.detectChanges();
    const outdated = http.expectOne(isOverview);
    http.expectOne('/api/items/1/listings/VINTED/closure').flush(null);
    fixture.detectChanges();

    expect(outdated.cancelled).toBe(true);
    http.expectOne(isOverview).flush(overview([]));
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('Nic nie czeka na zamknięcie');
    http.verify();
  });
});
