import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { NewItem } from './new-item';

describe('NewItem', () => {
  let fixture: ComponentFixture<NewItem>;
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(async () => {
    // jsdom does not implement object URLs.
    let next = 0;
    URL.createObjectURL = () => `blob:${next++}`;
    URL.revokeObjectURL = () => undefined;
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    localStorage.clear();
    fixture = TestBed.createComponent(NewItem);
    http = TestBed.inject(HttpTestingController);
    element = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/forms').flush({ supported: ['OLX', 'VINTED'] });
    await fixture.whenStable();
  });

  afterEach(() => http.verify());

  const submit = () => element.querySelector<HTMLButtonElement>('button[type=submit]');

  async function pick(...names: string[]) {
    const input = element.querySelector<HTMLInputElement>('[data-testid=gallery]')!;
    const files = names.map((name) => new File(['x'], name, { type: 'image/jpeg' }));
    Object.defineProperty(input, 'files', { value: files, configurable: true });
    input.dispatchEvent(new Event('change'));
    await fixture.whenStable();
  }

  it('offers sending only after a photo is picked', async () => {
    expect(submit()).toBeNull();

    await pick('a.jpg');

    expect(submit()?.disabled).toBe(false);
  });

  it('sends photos in order together with the note and starts over', async () => {
    await pick('a.jpg', 'b.jpg');
    await pick('c.jpg');
    const note = element.querySelector('textarea')!;
    note.value = 'Kurtka';
    note.dispatchEvent(new Event('input'));

    submit()!.click();
    await fixture.whenStable();

    expect(submit()?.disabled).toBe(true);
    // Anything added now would not be part of the request, and would be lost with the reset after it.
    const inputs = [...element.querySelectorAll<HTMLInputElement>('input, textarea')];
    expect(inputs.every((input) => input.matches(':disabled'))).toBe(true);
    const request = http.expectOne({ method: 'POST', url: '/api/items' });
    const body = request.request.body as FormData;
    expect(body.getAll('photos').map((photo) => (photo as File).name)).toEqual([
      'a.jpg',
      'b.jpg',
      'c.jpg',
    ]);
    expect(body.get('note')).toBe('Kurtka');
    expect(body.getAll('marketplaces')).toEqual(['OLX', 'VINTED']);
    request.flush({});
    await fixture.whenStable();
    expect(element.querySelectorAll('li')).toHaveLength(0);
    expect(element.querySelector('[role=status]')?.textContent).toContain('Wysłano');
  });

  it('keeps the photos when sending fails', async () => {
    await pick('a.jpg');
    submit()!.click();
    http.expectOne('/api/items').error(new ProgressEvent('error'));
    await fixture.whenStable();

    expect(element.querySelectorAll('li')).toHaveLength(1);
    expect(element.querySelector('[role=alert]')?.textContent).toContain('Brak połączenia');
    expect(submit()?.disabled).toBe(false);
  });

  it('remembers marketplaces whose forms should not be filled in', async () => {
    await pick('a.jpg');
    const [olx] = element.querySelectorAll<HTMLInputElement>('input[type=checkbox]');
    olx.click();
    await fixture.whenStable();
    submit()!.click();

    const request = http.expectOne({ method: 'POST', url: '/api/items' });
    expect((request.request.body as FormData).getAll('marketplaces')).toEqual(['VINTED']);
    expect(localStorage.getItem('marketplaces-without-form')).toBe('["OLX"]');
  });

  it('removes a photo', async () => {
    await pick('a.jpg', 'b.jpg');

    element.querySelector<HTMLButtonElement>('li button')!.click();
    await fixture.whenStable();

    expect(submit()?.textContent).toContain('(1)');
  });
});
