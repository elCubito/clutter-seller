import { Component, computed, effect, inject, input, OnInit, output, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormArray,
  FormControl,
  FormGroup,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { map, merge, startWith } from 'rxjs';
import {
  Draft,
  ItemCondition,
  ItemDetails,
  Marketplace,
  MarketplaceLimits,
  PackageSize,
} from '../core/items-api';
import { CONDITION_LABELS, MARKETPLACE_LABELS, MARKETPLACES, PACKAGE_LABELS } from '../core/labels';

const PATH_SEPARATOR = ' > ';

/** What the user decided during the review. */
export interface Review {
  /** Version of the item the form was filled from. */
  version: number;
  draft: Draft;
  price: number | null;
  /** Present when the user approves the item, absent when they only save it. */
  marketplaces?: Marketplace[];
}

type AttributeGroup = FormGroup<{ label: FormControl<string>; value: FormControl<string> }>;

/** Attributes are stored by name, so a repeated or half-filled one would silently disappear. */
function completeAndUnique(control: AbstractControl): ValidationErrors | null {
  const rows = (control as FormArray<AttributeGroup>)
    .getRawValue()
    .map(({ label, value }) => [label.trim().toLocaleLowerCase('pl'), value.trim()]);
  const labels = rows.map(([label]) => label).filter(Boolean);
  return rows.some(([label, value]) => !label !== !value) || new Set(labels).size < labels.length
    ? { attributes: true }
    : null;
}

/** Form for reviewing a draft. Fills itself from the item only once, so a reload does not undo any typing. */
@Component({
  selector: 'app-draft-form',
  imports: [ReactiveFormsModule],
  templateUrl: './draft-form.html',
  styleUrl: './draft-form.css',
})
export class DraftForm implements OnInit {
  readonly item = input.required<ItemDetails>();
  readonly limits = input.required<MarketplaceLimits[]>();
  readonly suggestedPrice = input<number | null>(null);
  readonly busy = input(false);
  readonly submitted = output<Review>();

  private readonly builder = inject(NonNullableFormBuilder);

  protected readonly form = this.builder.group({
    title: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(300)]],
    description: [
      '',
      [Validators.required, Validators.pattern(/\S/), Validators.maxLength(20_000)],
    ],
    condition: this.builder.control<ItemCondition>('GOOD'),
    packageSize: this.builder.control<PackageSize>('SMALL'),
    price: new FormControl<number | null>(null, [
      Validators.min(0.01),
      Validators.max(99_999_999),
      Validators.pattern(/^\d+(\.\d{1,2})?$/),
    ]),
    attributes: this.builder.array<AttributeGroup>([], completeAndUnique),
    categories: this.builder.group({ OLX: '', VINTED: '' }),
    marketplaces: this.builder.group({ OLX: true, VINTED: true }),
  });

  /** Not taken from the item: its later versions may contain changes this form does not show. */
  private version = 0;
  /** The suggested price put in by the form itself, as opposed to one decided by the user. */
  private filledPrice: number | null = null;

  private readonly value = toSignal(
    merge(this.form.valueChanges, this.form.statusChanges).pipe(
      startWith(null),
      map(() => this.form.getRawValue()),
    ),
    { requireSync: true },
  );

  protected readonly attempted = signal(false);
  /** Only the approval needs a price and a marketplace. */
  protected readonly attemptedApproval = signal(false);
  protected readonly title = computed(() => this.value().title);
  protected readonly description = computed(() => this.value().description);
  protected readonly selected = computed(() =>
    MARKETPLACES.filter((marketplace) => this.value().marketplaces[marketplace]),
  );
  /** Limits exceeded on the selected marketplaces; the text would be cut there. */
  protected readonly tooLong = computed(() =>
    this.limits()
      .filter(({ marketplace }) => this.selected().includes(marketplace))
      .flatMap(({ marketplace, titleMaxLength, descriptionMaxLength }) => [
        ...(this.title().length > titleMaxLength
          ? [`Tytuł jest za długi na ${MARKETPLACE_LABELS[marketplace]} (maks. ${titleMaxLength}).`]
          : []),
        ...(this.description().length > descriptionMaxLength
          ? [
              `Opis jest za długi na ${MARKETPLACE_LABELS[marketplace]} (maks. ${descriptionMaxLength}).`,
            ]
          : []),
      ]),
  );

  protected readonly marketplaces = MARKETPLACES;
  protected readonly marketplaceLabels = MARKETPLACE_LABELS;
  protected readonly conditions = Object.entries(CONDITION_LABELS);
  protected readonly packages = Object.entries(PACKAGE_LABELS);

  constructor() {
    effect(() => {
      const suggested = this.suggestedPrice();
      const { price } = this.form.controls;
      const untouched = price.value === null || price.value === this.filledPrice;
      if (suggested !== null && price.pristine && untouched) {
        price.setValue(suggested);
        this.filledPrice = suggested;
      }
    });
  }

  ngOnInit(): void {
    const { version, draft, price, listings, wantedMarketplaces } = this.item();
    this.version = version;
    if (!draft) {
      throw new Error('There is nothing to review without a draft');
    }
    Object.entries(draft.attributes).forEach(([label, value]) => this.addAttribute(label, value));
    this.form.patchValue({
      title: draft.title,
      description: draft.description,
      condition: draft.condition,
      packageSize: draft.packageSize,
      price,
      categories: {
        OLX: draft.categories.OLX?.path.join(PATH_SEPARATOR) ?? '',
        VINTED: draft.categories.VINTED?.path.join(PATH_SEPARATOR) ?? '',
      },
    });
    for (const marketplace of MARKETPLACES) {
      const control = this.form.controls.marketplaces.controls[marketplace];
      const listing = listings.find((other) => other.marketplace === marketplace);
      // Before the first approval there are no listings. Both marketplaces are the usual choice then.
      control.setValue(
        listings.length > 0
          ? listing !== undefined
          : wantedMarketplaces.length === 0 || wantedMarketplaces.includes(marketplace),
      );
      if (listing && listing.status !== 'PENDING') {
        // Already published, so it can no longer be dropped.
        control.disable();
      }
    }
  }

  get dirty(): boolean {
    return this.form.dirty;
  }

  /** Call after the changes have been stored. */
  markSaved(version: number): void {
    this.version = version;
    this.filledPrice = null;
    this.form.markAsPristine();
  }

  protected get attributes(): FormArray<AttributeGroup> {
    return this.form.controls.attributes;
  }

  protected addAttribute(label = '', value = ''): void {
    this.attributes.push(this.builder.group({ label, value }));
  }

  protected removeAttribute(index: number): void {
    this.attributes.removeAt(index);
    this.form.markAsDirty();
  }

  protected alternatives(marketplace: Marketplace): string[] {
    const suggestion = this.item().draft?.categories[marketplace];
    const paths = suggestion ? [suggestion.path, ...suggestion.alternatives] : [];
    return paths.map((path) => path.join(PATH_SEPARATOR));
  }

  protected submit(approve: boolean): void {
    this.attempted.set(true);
    this.attemptedApproval.set(approve);
    const { price } = this.form.controls;
    if (this.form.invalid || (approve && (price.value === null || this.selected().length === 0))) {
      return;
    }
    this.submitted.emit({
      version: this.version,
      draft: this.toDraft(),
      price: price.value,
      ...(approve ? { marketplaces: this.selected() } : {}),
    });
  }

  private toDraft(): Draft {
    const value = this.form.getRawValue();
    const original = this.item().draft!;
    const attributes = value.attributes
      .map(({ label, value }) => [label.trim(), value.trim()])
      .filter(([label, value]) => label && value);
    const categories: Draft['categories'] = {};
    for (const marketplace of MARKETPLACES) {
      const path = value.categories[marketplace]
        .split('>')
        .map((segment) => segment.trim())
        .filter(Boolean);
      if (path.length > 0) {
        const previous = original.categories[marketplace];
        const joined = path.join(PATH_SEPARATOR);
        // The path that was replaced stays at hand among the alternatives.
        const others = previous ? [previous.path, ...previous.alternatives] : [];
        categories[marketplace] = {
          path,
          alternatives: others.filter((other) => other.join(PATH_SEPARATOR) !== joined),
        };
      }
    }
    return {
      ...original,
      title: value.title.trim(),
      description: value.description.trim(),
      condition: value.condition,
      packageSize: value.packageSize,
      attributes: Object.fromEntries(attributes),
      categories,
    };
  }
}
