/** What happened to one value of the item. */
export interface FieldReport {
  label: string;
  /** Shown and offered for copying when the user has to enter it. */
  value: string;
  status: 'filled' | 'manual';
  note?: string;
}

export interface TransferResult {
  /** False when the page is not the form of the chosen marketplace; nothing was touched then. */
  recognized: boolean;
  fields: FieldReport[];
}
