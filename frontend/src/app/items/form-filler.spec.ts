import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { FormFiller } from './form-filler';

const URL = '/api/items/1/listings/OLX/form';

describe('FormFiller', () => {
  async function render(state: object) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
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

  it('starts filling in and cannot be started twice', async () => {
    const { http, fixture, element } = await render({});
    element.querySelector('button')!.click();
    http.expectOne({ method: 'POST', url: URL }).flush(null);
    fixture.detectChanges();
    http
      .expectOne(URL)
      .flush({ supported: true, status: 'RUNNING', failureReason: null, toCheck: [] });
    await fixture.whenStable();

    expect(element.textContent).toContain('Wypełniam formularz OLX');
    expect(element.querySelector('button')).toBeNull();
  });

  it('shows remarks and leaves publishing to the user', async () => {
    const { element } = await render({ status: 'FILLED', toCheck: ['Sprawdź <b>kategorię</b>.'] });

    expect(element.textContent).toContain('sam opublikuj');
    expect(element.querySelector('li')!.textContent).toBe('Sprawdź <b>kategorię</b>.');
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
      .expectOne({ method: 'POST', url: URL })
      .flush({ reason: 'FORMS_BUSY' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();

    expect(element.textContent).toContain('inny formularz');
  });

  it('shows nothing when the form cannot be filled in', async () => {
    const { element } = await render({ supported: false });

    expect(element.textContent!.trim()).toBe('');
  });
});
