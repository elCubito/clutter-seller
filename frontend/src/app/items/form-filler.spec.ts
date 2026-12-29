import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { FormFiller } from './form-filler';

const URL = '/api/items/1/listings/OLX/form';

describe('FormFiller', () => {
  async function render(state: object) {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(FormFiller);
    fixture.componentRef.setInput('itemId', '1');
    fixture.componentRef.setInput('marketplace', 'OLX');
    fixture.detectChanges();
    http
      .expectOne(URL)
      .flush({ supported: true, status: null, failureReason: null, toCheck: [], ...state });
    await fixture.whenStable();
    return { http, fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('starts filling in, which can then only be stopped', async () => {
    const { http, fixture, element } = await render({});
    element.querySelector('button')!.click();
    http.expectOne({ method: 'POST', url: `${URL}?repeat=false` }).flush(null);
    fixture.detectChanges();
    http
      .expectOne(URL)
      .flush({ supported: true, status: 'RUNNING', failureReason: null, toCheck: [] });
    await fixture.whenStable();

    expect(element.textContent).toContain('Wypełniam i publikuję formularz OLX');
    const buttons = element.querySelectorAll('button');
    expect([...buttons].map((button) => button.textContent!.trim())).toEqual(['Zatrzymaj']);

    buttons[0].click();
    http.expectOne({ method: 'DELETE', url: URL }).flush(null);
    fixture.detectChanges();
    http
      .expectOne({ method: 'GET', url: URL })
      .flush({ supported: true, status: 'STOPPED', failureReason: null, toCheck: [] });
    await fixture.whenStable();

    expect(element.textContent).toContain('Wypełnianie zatrzymane');
  });

  it('waits in the queue and can be taken out of it', async () => {
    const { http, element } = await render({ status: 'QUEUED', paused: true });

    expect(element.textContent).toContain('kolejka jest wstrzymana');
    const buttons = [...element.querySelectorAll('button')];
    expect(buttons.map((button) => button.textContent!.trim())).toEqual(['Usuń z kolejki']);
    buttons[0].click();

    http.expectOne({ method: 'DELETE', url: URL });
  });

  it('asks before publishing a second time', async () => {
    const { http, element } = await render({ status: 'PUBLISHED' });
    const ask = vi.spyOn(window, 'confirm').mockReturnValue(false);

    element.querySelector('button')!.click();
    http.expectNone({ method: 'POST', url: `${URL}?repeat=true` });
    ask.mockReturnValue(true);
    element.querySelector('button')!.click();

    http.expectOne({ method: 'POST', url: `${URL}?repeat=true` });
    ask.mockRestore();
  });

  it('shows remarks and leaves an unpublished form to the user', async () => {
    const { element } = await render({ status: 'FILLED', toCheck: ['Sprawdź <b>kategorię</b>.'] });

    expect(element.textContent).toContain('ale nieopublikowany');
    expect(element.querySelector('li')!.textContent).toBe('Sprawdź <b>kategorię</b>.');
  });

  it('tells when the listing is recorded', async () => {
    const { http, fixture } = await render({ status: 'RUNNING' });
    const listed = vi.fn();
    fixture.componentInstance.listed.subscribe(listed);

    fixture.nativeElement.querySelector('button').click();
    http.expectOne({ method: 'DELETE', url: URL }).flush(null);
    fixture.detectChanges();
    http.expectOne({ method: 'GET', url: URL }).flush({
      supported: true,
      status: 'PUBLISHED',
      url: 'https://www.olx.pl/1',
      failureReason: null,
      toCheck: [],
    });
    await fixture.whenStable();

    expect(listed).toHaveBeenCalledOnce();
  });

  it('explains a failure of AI', async () => {
    const { element } = await render({ status: 'FAILED', failureReason: 'UNAVAILABLE' });

    expect(element.querySelector('[role=alert]')!.textContent).toContain('Claude Code zalogowany');
  });

  it('warns about a form with old data', async () => {
    const { element } = await render({ status: 'OUTDATED' });

    expect(element.querySelector('[role=alert]')!.textContent).toContain('Zamknij jego kartę');
    expect(element.querySelector('button')!.textContent).toContain('Wypełnij jeszcze raz');
  });

  it('explains a refusal', async () => {
    const { http, fixture, element } = await render({});
    element.querySelector('button')!.click();
    http
      .expectOne({ method: 'POST', url: `${URL}?repeat=false` })
      .flush({ reason: 'TEXT_TOO_SHORT' }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    http
      .expectOne(URL)
      .flush({ supported: true, status: null, url: null, failureReason: null, toCheck: [] });
    await fixture.whenStable();

    expect(element.textContent).toContain('za krótki');
  });

  it('shows nothing when the form cannot be filled in', async () => {
    const { element } = await render({ supported: false });

    expect(element.textContent!.trim()).toBe('');
  });
});
