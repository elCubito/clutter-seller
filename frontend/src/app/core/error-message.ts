import { HttpErrorResponse } from '@angular/common/http';

/** RFC 9457 body of an error response, with the extensions our backend adds. */
interface Problem {
  detail?: string;
  reason?: string;
  photoIndex?: number;
}

const PHOTO_REASONS: Record<string, string> = {
  UNSUPPORTED_FORMAT: 'ma nieobsługiwany format (tylko JPEG i PNG)',
  TOO_MANY_PIXELS: 'ma za dużą rozdzielczość',
  UNREADABLE: 'jest uszkodzone lub niekompletne',
};

const LINK_REASONS: Record<string, string> = {
  INVALID_URL: 'To nie jest link do ogłoszenia w tym serwisie. Skopiuj go z paska adresu.',
  DUPLICATE_URL: 'Ten link jest już przypisany do innego ogłoszenia.',
};

const FORM_REASONS: Record<string, string> = {
  MAYBE_PUBLISHED:
    'To ogłoszenie mogło już zostać dodane. Sprawdź to w serwisie, zanim wypełnisz formularz jeszcze raz.',
  ONLY_MARKETPLACE:
    'To jedyny serwis tego przedmiotu. Jeśli w ogóle nie chcesz go wystawiać, usuń przedmiot.',
  FORMS_UNSUPPORTED: 'Tego formularza aplikacja nie potrafi wypełnić.',
  TEXT_TOO_SHORT:
    'Tytuł lub opis jest za krótki dla tego serwisu (OLX wymaga 16 znaków tytułu i 40 opisu). Popraw opis i zatwierdź ponownie.',
};

/** Turns a failed request into a message for the user. */
export function errorMessage(error: unknown): string {
  if (!(error instanceof HttpErrorResponse)) {
    return 'Coś poszło nie tak. Spróbuj ponownie.';
  }
  const problem: Problem = error.error && typeof error.error === 'object' ? error.error : {};
  const photoReason = problem.reason && PHOTO_REASONS[problem.reason];
  if (photoReason) {
    const which = problem.photoIndex == null ? 'Zdjęcie' : `Zdjęcie nr ${problem.photoIndex + 1}`;
    return `${which} ${photoReason}.`;
  }
  const linkReason =
    problem.reason && (LINK_REASONS[problem.reason] ?? FORM_REASONS[problem.reason]);
  if (linkReason) {
    return linkReason;
  }
  switch (error.status) {
    case 0:
      return 'Brak połączenia z serwerem. Sprawdź, czy jesteś w sieci domowej.';
    case 401:
      return 'Sesja wygasła. Odśwież stronę i zaloguj się ponownie.';
    case 404:
      return 'Nie znaleziono. Możliwe, że przedmiot został usunięty.';
    case 409:
      return 'Przedmiot zmienił się w międzyczasie. Odśwież stronę i spróbuj ponownie.';
    case 413:
      return 'Zdjęcia są za duże (maks. 15 MB na zdjęcie, 100 MB razem).';
    default:
      return `Serwer zgłosił błąd (${error.status}). Spróbuj ponownie.`;
  }
}
