import { HttpErrorResponse } from '@angular/common/http';
import { errorMessage } from './error-message';

describe('errorMessage', () => {
  it('names the rejected photo, counting from one', () => {
    const error = new HttpErrorResponse({
      status: 415,
      error: { reason: 'UNSUPPORTED_FORMAT', photoIndex: 1 },
    });

    expect(errorMessage(error)).toBe('Zdjęcie nr 2 ma nieobsługiwany format (tylko JPEG i PNG).');
  });

  it('explains a lost connection', () => {
    expect(errorMessage(new HttpErrorResponse({ status: 0 }))).toContain('Brak połączenia');
  });

  it('copes with a body that is not a problem document', () => {
    expect(errorMessage(new HttpErrorResponse({ status: 500, error: '<html>' }))).toContain('500');
    expect(errorMessage(new Error('x'))).toContain('Spróbuj ponownie');
  });
});
