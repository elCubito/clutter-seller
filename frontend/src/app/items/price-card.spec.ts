import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { registerLocaleData } from '@angular/common';
import localePl from '@angular/common/locales/pl';
import { LOCALE_ID } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PriceCard } from './price-card';

registerLocaleData(localePl);

const URL = '/api/items/1/prices';

describe('PriceCard', () => {
  let fixture: ComponentFixture<PriceCard>;
  let http: HttpTestingController;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: LOCALE_ID, useValue: 'pl' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PriceCard);
    fixture.componentRef.setInput('itemId', '1');
    fixture.detectChanges();
  });

  afterEach(() => vi.useRealTimers());

  const text = () => fixture.nativeElement.textContent as string;

  async function pass(ms: number) {
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(ms);
    fixture.detectChanges();
  }

  const prices = (status: string, offers: number, failureReason: string | null = null) => ({
    status,
    failureReason,
    statistics: offers
      ? {
          count: offers,
          rejected: 0,
          min: 10,
          max: 90,
          average: 50,
          median: 50,
          lowerQuartile: 20,
          upperQuartile: 80,
        }
      : null,
    suggestedPrice: offers ? 50 : null,
    offers: Array.from({ length: offers }, (_, i) => ({
      title: `Oferta ${i}`,
      price: 10 + i,
      condition: null,
      source: 'OLX',
      url: `https://example.com/${i}`,
    })),
  });

  it('survives a failed request while waiting and shows the result later', async () => {
    http.expectOne(URL).flush(prices('PENDING', 0));
    await pass(3000);
    expect(text()).toContain('AI szuka podobnych ofert');

    http.expectOne(URL).flush('', { status: 503, statusText: 'Unavailable' });
    await pass(0);
    expect(text()).toContain('Serwer zgłosił błąd (503)');
    expect(text()).toContain('Wczytaj ponownie');

    await pass(10_000);
    http.expectOne(URL).flush(prices('DONE', 7));
    await pass(0);
    expect(text()).toContain('Sugerowana cena: 50\u00a0zł');
    expect(fixture.nativeElement.querySelectorAll('li')).toHaveLength(5);
    expect(text()).toContain('Pokaż wszystkie (7)');
  });

  it('waits for the automatic retry after a usage limit', async () => {
    http.expectOne(URL).flush(prices('FAILED', 0, 'RATE_LIMITED'));
    await pass(60_000);

    http.expectOne(URL).flush(prices('DONE', 0));
    await pass(0);
    expect(text()).toContain('Nie znaleziono podobnych ofert');
  });

  it('offers a search when there was none', async () => {
    http.expectOne(URL).flush(null, { status: 204, statusText: 'No Content' });
    await pass(0);

    fixture.nativeElement.querySelector('button').click();

    http.expectOne({ method: 'POST', url: URL }).flush(null);
    await pass(0);
    http.expectOne(URL).flush(prices('PENDING', 0));
    await pass(0);
    expect(text()).toContain('AI szuka podobnych ofert');
  });
});
