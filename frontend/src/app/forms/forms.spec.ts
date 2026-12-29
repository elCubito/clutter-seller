import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Forms } from './forms';

const FORM = {
  itemId: '1',
  title: 'Kurtka',
  price: 70,
  mainPhotoId: 'a',
  marketplace: 'OLX',
  url: null,
  unwanted: false,
  status: 'PUBLISHED',
  failureReason: null,
  toCheck: [],
};

describe('Forms', () => {
  async function render(state: object) {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Forms);
    const load = async (loaded: object) => {
      fixture.detectChanges();
      http.expectOne({ method: 'GET', url: '/api/forms' }).flush({
        supported: ['OLX', 'VINTED'],
        pause: null,
        preparing: 0,
        toDecide: [],
        forms: [],
        ...loaded,
      });
      await fixture.whenStable();
    };
    await load(state);
    const element = fixture.nativeElement as HTMLElement;
    const button = (label: string) =>
      [...element.querySelectorAll('button')].find((each) => each.textContent!.includes(label))!;
    return { http, element, load, button };
  }

  it('stops the queue and resumes it', async () => {
    const forms = [FORM, { ...FORM, marketplace: 'VINTED', status: 'RUNNING' }];
    const { http, element, load, button } = await render({ forms, preparing: 2 });
    expect(element.textContent).toContain('do sprawdzenia: 1, w kolejce: 1');
    expect(element.textContent).toContain('AI przygotowuje przedmioty: 2');

    button('Zatrzymaj kolejkę').click();
    http.expectOne({ method: 'POST', url: '/api/forms/pause' }).flush(null);
    await load({ forms, pause: 'LOGIN_REQUIRED' });
    expect(element.textContent).toContain('prosi o zalogowanie');
    button('Wznów kolejkę').click();

    http.expectOne({ method: 'DELETE', url: '/api/forms/pause' });
  });

  it('keeps links typed in while the list reloads after saving another one', async () => {
    const forms = [FORM, { ...FORM, itemId: '2' }];
    const { http, element, load } = await render({ forms });
    const [first, second] = element.querySelectorAll('input');
    first.value = 'https://www.olx.pl/1';
    second.value = 'https://www.olx.pl/2';

    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    const request = http.expectOne('/api/items/1/listings/OLX/publication');
    expect(request.request.body).toEqual({ url: 'https://www.olx.pl/1' });
    request.flush(null);
    await load({ forms: [forms[1]] });

    const inputs = [...element.querySelectorAll('input')];
    expect(inputs.map((input) => input.value)).toEqual(['https://www.olx.pl/2']);
  });

  it('links to published listings until the user has checked them', async () => {
    const url = 'https://www.olx.pl/1';
    const { http, element, button } = await render({
      forms: [{ ...FORM, url, toCheck: ['Sprawdź kategorię.'] }],
    });
    expect(element.textContent).toContain('Sprawdź kategorię.');
    expect(element.querySelector(`a[href="${url}"]`)).not.toBeNull();
    expect(element.querySelector('input')).toBeNull();

    button('Sprawdzone').click();

    http.expectOne({ method: 'DELETE', url: '/api/items/1/listings/OLX/form' });
  });

  it('warns about a listing that should not be online any more', async () => {
    const { element, button } = await render({
      forms: [{ ...FORM, unwanted: true, status: 'STOPPED' }],
    });

    expect(element.textContent).toContain('nie jest już do wystawienia na OLX');
    expect(element.querySelector('input')).toBeNull();
    expect(button('Sprawdzone')).toBeDefined();
  });

  it('gives up a marketplace', async () => {
    const { http, button } = await render({ forms: [{ ...FORM, status: 'FILLED' }] });

    button('Nie wystawiam na OLX').click();

    http.expectOne({ method: 'DELETE', url: '/api/items/1/listings/OLX' });
  });

  it('asks before publishing again', async () => {
    const { http, button } = await render({ forms: [{ ...FORM, status: 'FAILED' }] });
    const ask = vi.spyOn(window, 'confirm').mockReturnValue(false);
    button('Wypełnij jeszcze raz').click();
    http.expectNone('/api/items/1/listings/OLX/form?repeat=true');

    ask.mockReturnValue(true);
    button('Wypełnij jeszcze raz').click();

    http.expectOne({ method: 'POST', url: '/api/items/1/listings/OLX/form?repeat=true' });
    ask.mockRestore();
  });

  it('points to items that need a decision', async () => {
    const { element } = await render({
      toDecide: [{ itemId: '3', title: null, note: 'lampa', mainPhotoId: 'b' }],
    });

    const link = element.querySelector<HTMLAnchorElement>('section a')!;
    expect(link.textContent).toContain('lampa');
    expect(link.getAttribute('href')).toBe('/items/3');
  });
});
