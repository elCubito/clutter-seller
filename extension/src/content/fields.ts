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

/** Finds a control whose name is exactly one of the labels; earlier labels win. */
export function findByExactLabel(root: ParentNode, labels: readonly string[]): FormControl | null {
  return find(root, labels, (name, label) => name === label);
}

/**
 * Finds a control by its label or, when there is no such control, by the beginning of the label. Only for fields
 * that no other one can be mistaken for: "Cena" would also match "Cena wysyłki".
 */
export function findByLabel(root: ParentNode, labels: readonly string[]): FormControl | null {
  return (
    findByExactLabel(root, labels) ??
    find(
      root,
      labels,
      (name, label) => /^[ ,(]/.test(name.slice(label.length)) && name.startsWith(label),
    )
  );
}

function find(
  root: ParentNode,
  labels: readonly string[],
  matches: (name: string, label: string) => boolean,
): FormControl | null {
  const controls = Array.from(root.querySelectorAll(CONTROLS)).filter(isUsable);
  for (const label of labels.map(normalize)) {
    const found = controls.find((control) => namesOf(control).some((name) => matches(name, label)));
    if (found) {
      return found;
    }
  }
  return null;
}
