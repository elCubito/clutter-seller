import { type FormControl, normalize } from './fields';

/**
 * Sets the value the way typing would. Frameworks such as React replace the `value` property of the element, so the
 * original setter has to be used, and they learn about the change from the events.
 *
 * @returns whether the control took the value
 */
export function fillControl(control: FormControl, value: string): boolean {
  if (control instanceof HTMLSelectElement) {
    return select(control, value);
  }
  if (control.type === 'radio') {
    return check(control as HTMLInputElement, value);
  }
  if (control.readOnly || !isTextual(control) || isCustomDropdown(control)) {
    return false;
  }
  if (control.maxLength >= 0 && value.length > control.maxLength) {
    return false;
  }
  const prototype =
    control instanceof HTMLTextAreaElement
      ? HTMLTextAreaElement.prototype
      : HTMLInputElement.prototype;
  control.focus();
  setNatively(prototype, control, value);
  control.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText' }));
  control.dispatchEvent(new Event('change', { bubbles: true }));
  control.blur();
  return control.value.replace(/\r\n/g, '\n') === value;
}

/** The decimal separator depends on the kind of the field. */
export function formatPrice(control: FormControl, price: number): string {
  const text = Number.isInteger(price) ? String(price) : price.toFixed(2);
  return control.type === 'number' ? text : text.replace('.', ',');
}

/**
 * Hands the photos over to the form.
 *
 * @returns how many photos the field could take; 0 when there is no suitable field
 */
export function fillPhotos(root: ParentNode, photos: readonly File[]): number {
  const inputs = Array.from(root.querySelectorAll<HTMLInputElement>('input[type=file]')).filter(
    ({ accept, disabled }) => !disabled && (!accept || /image|\.jpe?g/i.test(accept)),
  );
  const input = inputs.find(({ multiple }) => multiple) ?? inputs[0];
  if (!input) {
    return 0;
  }
  const taken = input.multiple ? photos : photos.slice(0, 1);
  const transfer = new DataTransfer();
  taken.forEach((photo) => transfer.items.add(photo));
  input.files = transfer.files;
  input.dispatchEvent(new Event('input', { bubbles: true }));
  input.dispatchEvent(new Event('change', { bubbles: true }));
  return taken.length;
}

/** Text typed into a custom dropdown looks right but selects nothing. */
function isCustomDropdown(control: FormControl): boolean {
  const popup = control.getAttribute('aria-haspopup');
  const autocomplete = control.getAttribute('aria-autocomplete');
  return (
    control.getAttribute('role') === 'combobox' ||
    control.hasAttribute('list') ||
    (popup !== null && popup !== 'false') ||
    (autocomplete !== null && autocomplete !== 'none')
  );
}

function isTextual(control: FormControl): boolean {
  return ['text', 'number', 'tel', 'search', 'textarea'].includes(control.type);
}

function setNatively(prototype: object, control: FormControl, value: string): void {
  Object.getOwnPropertyDescriptor(prototype, 'value')!.set!.call(control, value);
}

function select(control: HTMLSelectElement, value: string): boolean {
  const option = Array.from(control.options).find(
    ({ text, disabled }) => !disabled && normalize(text) === normalize(value),
  );
  if (!option) {
    return false;
  }
  setNatively(HTMLSelectElement.prototype, control, option.value);
  control.dispatchEvent(new Event('input', { bubbles: true }));
  control.dispatchEvent(new Event('change', { bubbles: true }));
  return true;
}

function check(radio: HTMLInputElement, value: string): boolean {
  const labels = Array.from(radio.labels ?? [], (label) => normalize(label.textContent));
  if (!labels.includes(normalize(value))) {
    return false;
  }
  // Frameworks listen for the click. It selects an option and cannot submit the form.
  radio.click();
  return radio.checked;
}

/** Finds the option of a group of radio buttons under a common label. */
export function findRadio(
  root: ParentNode,
  groupLabels: readonly string[],
  value: string,
): HTMLInputElement | null {
  const wanted = groupLabels.map(normalize);
  const groups = Array.from(root.querySelectorAll('fieldset, [role=radiogroup]')).filter(
    (group) => {
      const labelledBy = group.getAttribute('aria-labelledby');
      const name =
        group.querySelector('legend')?.textContent ??
        group.getAttribute('aria-label') ??
        (labelledBy && group.ownerDocument.getElementById(labelledBy)?.textContent);
      return wanted.includes(normalize(name));
    },
  );
  const radios = groups.flatMap((group) =>
    Array.from(group.querySelectorAll<HTMLInputElement>('input[type=radio]:not(:disabled)')),
  );
  return (
    radios.find((radio) =>
      Array.from(radio.labels ?? []).some(
        (label) => normalize(label.textContent) === normalize(value),
      ),
    ) ?? null
  );
}
