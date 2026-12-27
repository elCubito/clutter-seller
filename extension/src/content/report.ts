/** What happened to one value of the item. */
export interface FieldReport {
  label: string;
  /** Shown and offered for copying when the user has to enter it. */
  value: string;
  status: 'filled' | 'manual';
  note?: string;
}

export interface TransferResult {
  /** Why nothing in the page was touched, null when the form has been filled in. */
  problem: 'NOT_THE_FORM' | 'OTHER_ITEM' | null;
  fields: FieldReport[];
}
