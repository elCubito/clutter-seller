import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ItemPage } from './item-page';

describe('ItemPage', () => {
  it('blocks moving photos until the new order is loaded', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ItemPage);
    fixture.componentRef.setInput('id', '1');
    const item = (...ids: string[]) => ({
      id: '1',
      version: 0,
      status: 'GENERATION_FAILED',
      note: null,
      createdAt: '2026-01-01T10:00:00Z',
      photos: ids.map((id, position) => ({ id, position, width: 1, height: 1 })),
      listings: [],
    });
    const enabledMoves = () =>
      fixture.nativeElement.querySelectorAll('app-photo-strip button:not(:disabled)');
    fixture.detectChanges();
    http.expectOne('/api/marketplaces').flush([]);
    http.expectOne('/api/items/1').flush(item('a', 'b', 'c'));
    await fixture.whenStable();
    expect(enabledMoves()).toHaveLength(4);

    enabledMoves()[0].click();
    http.expectOne('/api/items/1/photos/order').flush(null);
    fixture.detectChanges();

    expect(enabledMoves()).toHaveLength(0);
    http.expectOne('/api/items/1').flush(item('b', 'a', 'c'));
    await fixture.whenStable();
    expect(enabledMoves()).toHaveLength(4);
  });

  it('shows an item to be approved automatically read-only until the user steps in', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ItemPage);
    fixture.componentRef.setInput('id', '1');
    const load = async (approvedAutomatically: boolean) => {
      fixture.detectChanges();
      http.expectOne({ method: 'GET', url: '/api/items/1' }).flush({
        id: '1',
        version: 1,
        status: 'READY_FOR_REVIEW',
        note: null,
        price: null,
        createdAt: '2026-01-01T10:00:00Z',
        photos: [],
        listings: [],
        wantedMarketplaces: ['OLX'],
        approvedAutomatically,
        draft: {
          title: 'Kurtka',
          description: 'Ciepła.',
          condition: 'GOOD',
          packageSize: 'SMALL',
          attributes: {},
          categories: {},
          searchPhrases: [],
        },
      });
      await Promise.resolve();
      fixture.detectChanges();
    };
    await load(true);
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('app-draft-form')).toBeNull();

    [...element.querySelectorAll('button')]
      .find((button) => button.textContent!.includes('Najpierw sam sprawdzę'))!
      .click();
    http.expectOne({ method: 'DELETE', url: '/api/items/1/automatic-approval' }).flush(null);
    await load(false);

    expect(element.querySelector('app-draft-form')).not.toBeNull();
  });
});
