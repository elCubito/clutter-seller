import { FailureReason, ItemCondition, Marketplace, PackageSize } from './items-api';

export const CONDITION_LABELS: Record<ItemCondition, string> = {
  NEW_WITH_TAGS: 'Nowy z metką',
  NEW_WITHOUT_TAGS: 'Nowy bez metki',
  VERY_GOOD: 'Bardzo dobry',
  GOOD: 'Dobry',
  SATISFACTORY: 'Zadowalający',
  DAMAGED: 'Uszkodzony',
};

export const PACKAGE_LABELS: Record<PackageSize, string> = {
  SMALL: 'Mała',
  MEDIUM: 'Średnia',
  LARGE: 'Duża',
};

export const MARKETPLACES: readonly Marketplace[] = ['OLX', 'VINTED'];

export const MARKETPLACE_LABELS: Record<Marketplace, string> = { OLX: 'OLX', VINTED: 'Vinted' };

/** Asked before filling in a form again that may have been published already. */
export const REPEAT_QUESTION =
  'Sprawdź najpierw w serwisie, czy ogłoszenie nie zostało już dodane. Wypełnić formularz i opublikować od nowa?';

export const FORM_FAILURES: Record<FailureReason, string> = {
  INVALID_OUTPUT: 'AI nie dokończyło formularza. Sprawdź kartę w Chrome albo spróbuj ponownie.',
  TIMEOUT: 'Wypełnianie trwało za długo. Sprawdź kartę w Chrome albo spróbuj ponownie.',
  RATE_LIMITED: 'Wyczerpany limit subskrypcji Claude. Spróbuj ponownie za jakiś czas.',
  UNAVAILABLE:
    'Nie udało się uruchomić Claude. Sprawdź, czy Chrome jest otwarty z włączoną wtyczką Claude, a Claude Code zalogowany (polecenie claude, potem /login; sam token nie wystarcza).',
};

export const AI_FAILURES: Record<FailureReason, string> = {
  INVALID_OUTPUT: 'AI nie przygotowało poprawnej odpowiedzi. Spróbuj ponownie.',
  TIMEOUT: 'AI nie zdążyło odpowiedzieć. Spróbuj ponownie.',
  RATE_LIMITED:
    'Wyczerpany limit subskrypcji Claude. Aplikacja sama spróbuje ponownie za jakiś czas.',
  UNAVAILABLE:
    'Nie można połączyć się z AI. Sprawdź internet i token CLAUDE_CODE_OAUTH_TOKEN, potem spróbuj ponownie.',
};
