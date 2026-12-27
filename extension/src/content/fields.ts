export type FormControl = HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement;

/** Makes labels comparable: "Tytuł ogłoszenia *" and "tytuł  ogłoszenia" are the same. */
export function normalize(text: string | null | undefined): string {
  return (text ?? '').replace(/[*:]/g, ' ').replace(/\s+/g, ' ').trim().toLocaleLowerCase('pl');
}

const CONTROLS = 'input, textarea, select';

function isUsable(control: Element | null | undefined): control is FormControl {
  return (
    !!control &&
    control.matches(CONTROLS) &&
    !(control as FormControl).disabled &&
    (control as HTMLInputElement).type !== 'hidden'
  );
}

/** Names of a control as a person or a screen reader would find them, the most reliable first. */
function namesOf(control: FormControl): string[] {
  const labelledBy = (control.getAttribute('aria-labelledby') ?? '')
    .split(/\s+/)
    .filter(Boolean)
    .map((id) => control.ownerDocument.getElementById(id)?.textContent ?? '')
    .join(' ');
  return [
    labelledBy,
    control.getAttribute('aria-label') ?? '',
    ...Array.from(control.labels ?? [], (label) => label.textContent ?? ''),
    control.getAttribute('placeholder') ?? '',
  ]
    .map(normalize)
    .filter(Boolean);
}

/**
 * Finds a control by its visible label. An exact match wins over a label that only starts with the text, so that
 * "Cena" does not end up in "Cena wysyłki".
 */
export function findByLabel(root: ParentNode, labels: readonly string[]): FormControl | null {
  const controls = Array.from(root.querySelectorAll(CONTROLS)).filter(isUsable);
  const wanted = labels.map(normalize);
  const matching = (matches: (name: string, label: string) => boolean) => {
    for (const label of wanted) {
      const found = controls.find((control) =>
        namesOf(control).some((name) => matches(name, label)),
      );
      if (found) {
        return found;
      }
    }
    return null;
  };
  return (
    matching((name, label) => name === label) ??
    matching((name, label) => name.startsWith(`${label} `) || name.startsWith(`${label},`))
  );
}
