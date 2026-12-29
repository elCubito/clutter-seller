import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { Observable } from 'rxjs';

export type ItemStatus =
  | 'NEW'
  | 'PROCESSING'
  | 'READY_FOR_REVIEW'
  | 'GENERATION_FAILED'
  | 'APPROVED'
  | 'LISTED'
  | 'SOLD'
  | 'ARCHIVED';

export type FailureReason = 'INVALID_OUTPUT' | 'TIMEOUT' | 'RATE_LIMITED' | 'UNAVAILABLE';
export type Marketplace = 'OLX' | 'VINTED';
export type ItemCondition =
  'NEW_WITH_TAGS' | 'NEW_WITHOUT_TAGS' | 'VERY_GOOD' | 'GOOD' | 'SATISFACTORY' | 'DAMAGED';
export type PackageSize = 'SMALL' | 'MEDIUM' | 'LARGE';

export interface CategorySuggestion {
  path: string[];
  alternatives: string[][];
}

export interface Draft {
  title: string;
  description: string;
  condition: ItemCondition;
  packageSize: PackageSize;
  attributes: Record<string, string>;
  categories: Partial<Record<Marketplace, CategorySuggestion>>;
  searchPhrases: string[];
}

/** AI is working on the item or will soon, so it changes without the user doing anything. */
export const isWaitingForAi = (status: ItemStatus) => status === 'NEW' || status === 'PROCESSING';

/** How soon to check the item again, or null when nothing but the user changes it. */
export function refreshDelay(status: ItemStatus): number | null {
  if (isWaitingForAi(status)) {
    return 3_000;
  }
  // After reaching a usage limit the server tries again by itself, but not soon.
  return status === 'GENERATION_FAILED' ? 60_000 : null;
}

/** Like `refreshDelay`, but also waits for the approval that follows by itself once the price is known. */
export const itemRefreshDelay = (item: Pick<ItemSummary, 'status' | 'approvedAutomatically'>) =>
  item.status === 'READY_FOR_REVIEW' && item.approvedAutomatically
    ? 5_000
    : refreshDelay(item.status);

export interface ItemSummary {
  id: string;
  status: ItemStatus;
  /** Missing until AI generates a draft. */
  title: string | null;
  price: number | null;
  note: string | null;
  /** Their forms will be filled in right after the approval; empty after it. */
  wantedMarketplaces: Marketplace[];
  /** The approval will not wait for the user. */
  approvedAutomatically: boolean;
  createdAt: string;
  photoCount: number;
  mainPhotoId: string | null;
}

export interface Photo {
  id: string;
  position: number;
  width: number;
  height: number;
}

export type ListingStatus = 'PENDING' | 'ACTIVE' | 'CLOSED';
export type CloseReason = 'SOLD' | 'EXPIRED' | 'WITHDRAWN';

export interface Listing {
  marketplace: Marketplace;
  status: ListingStatus;
  url: string | null;
  listedAt: string | null;
  closedAt: string | null;
  closeReason: CloseReason | null;
  soldPrice: number | null;
}

export interface MarketplaceLimits {
  marketplace: Marketplace;
  titleMaxLength: number;
  descriptionMaxLength: number;
}

export interface ItemDetails {
  id: string;
  version: number;
  status: ItemStatus;
  failureReason: FailureReason | null;
  note: string | null;
  draft: Draft | null;
  price: number | null;
  /** Their forms will be filled in right after the approval; empty after it. */
  wantedMarketplaces: Marketplace[];
  /** The approval will not wait for the user. */
  approvedAutomatically: boolean;
  createdAt: string;
  updatedAt: string;
  photos: Photo[];
  listings: Listing[];
}

export interface Offer {
  title: string;
  price: number;
  condition: string | null;
  source: string;
  url: string;
}

export interface PriceDetails {
  status: 'PENDING' | 'DONE' | 'FAILED';
  failureReason: FailureReason | null;
  statistics: {
    count: number;
    rejected: number;
    min: number;
    max: number;
    average: number;
    median: number;
    lowerQuartile: number;
    upperQuartile: number;
  } | null;
  suggestedPrice: number | null;
  offers: Offer[];
}

export type FormStatus =
  | 'QUEUED'
  | 'RUNNING'
  | 'PUBLISHED'
  | 'FILLED'
  | 'LOGIN_REQUIRED'
  | 'FAILED'
  | 'STOPPED'
  | 'OUTDATED';

/** State of filling in the form of a marketplace in Chrome. */
export interface FormFilling {
  supported: boolean;
  /** Null when nobody has asked for it. */
  status: FormStatus | null;
  /** Link of the listing; null until it is recorded. */
  url: string | null;
  failureReason: FailureReason | null;
  toCheck: string[];
  /** The queue of forms is paused. */
  paused: boolean;
}

const ITEMS = '/api/items';

export const photoUrl = (itemId: string, photoId: string) => `${ITEMS}/${itemId}/photos/${photoId}`;
export const thumbnailUrl = (itemId: string, photoId: string) =>
  `${photoUrl(itemId, photoId)}/thumbnail`;

@Service()
export class ItemsApi {
  private readonly http = inject(HttpClient);

  /** Call in an injection context; reloads when the returned resource is asked to. */
  list() {
    return httpResource<ItemSummary[]>(() => ITEMS);
  }

  /** Call in an injection context; loads again when the id changes. */
  details(id: () => string) {
    return httpResource<ItemDetails>(() => `${ITEMS}/${id()}`);
  }

  /** Call in an injection context. The value is null when nobody has asked for prices of the item yet. */
  prices(id: () => string) {
    return httpResource<PriceDetails | null>(() => `${ITEMS}/${id()}/prices`);
  }

  /** Asks AI to look for similar offers. */
  findPrices(id: string): Observable<void> {
    return this.http.post<void>(`${ITEMS}/${id}/prices`, null);
  }

  /** @param marketplaces where to list the item without a review */
  create(photos: File[], note: string, marketplaces: Marketplace[]): Observable<ItemDetails> {
    const form = new FormData();
    photos.forEach((photo) => form.append('photos', photo));
    form.append('note', note);
    marketplaces.forEach((marketplace) => form.append('marketplaces', marketplace));
    return this.http.post<ItemDetails>(ITEMS, form);
  }

  /** Asks AI for a new draft. */
  generate(id: string): Observable<void> {
    return this.http.post<void>(`${ITEMS}/${id}/generation`, null);
  }

  /** Call in an injection context. */
  marketplaces() {
    return httpResource<MarketplaceLimits[]>(() => '/api/marketplaces', { defaultValue: [] });
  }

  /** Fails with 409 when the item has changed since the given version; returns the new one. */
  edit(
    id: string,
    edited: { version: number; draft: Draft; price: number | null },
  ): Observable<{ version: number }> {
    return this.http.put<{ version: number }>(`${ITEMS}/${id}/draft`, edited);
  }

  approve(id: string, marketplaces: Marketplace[]): Observable<void> {
    return this.http.post<void>(`${ITEMS}/${id}/approval`, { marketplaces });
  }

  /** The user wants to review an item that would be approved automatically. */
  leaveToUser(id: string): Observable<void> {
    return this.http.delete<void>(`${ITEMS}/${id}/automatic-approval`);
  }

  /** Takes an approved item back for editing. */
  reopen(id: string): Observable<void> {
    return this.http.delete<void>(`${ITEMS}/${id}/approval`);
  }

  /** Gives up listing the item on a marketplace where it has not been published. */
  dropMarketplace(id: string, marketplace: Marketplace): Observable<void> {
    return this.http.delete<void>(`${ITEMS}/${id}/listings/${marketplace}`);
  }

  /** Has an approved item listed on one more marketplace. */
  addMarketplace(id: string, marketplace: Marketplace): Observable<void> {
    return this.http.put<void>(`${ITEMS}/${id}/listings/${marketplace}`, null);
  }

  /** Records that the user has published the item. */
  publish(id: string, marketplace: Marketplace, url: string): Observable<void> {
    return this.http.post<void>(`${ITEMS}/${id}/listings/${marketplace}/publication`, { url });
  }

  /** Call in an injection context. */
  formFilling(id: () => string, marketplace: () => Marketplace) {
    return httpResource<FormFilling>(() => `${ITEMS}/${id()}/listings/${marketplace()}/form`);
  }

  /**
   * Queues the form to be filled in and published in Chrome on the computer where the server runs.
   * @param repeat the user has confirmed that an earlier attempt did not publish the item
   */
  fillForm(id: string, marketplace: Marketplace, repeat: boolean): Observable<void> {
    return this.http.post<void>(`${ITEMS}/${id}/listings/${marketplace}/form`, null, {
      params: { repeat },
    });
  }

  /** Also forgets a published form whose remarks the user has seen. */
  stopFillingForm(id: string, marketplace: Marketplace): Observable<void> {
    return this.http.delete<void>(`${ITEMS}/${id}/listings/${marketplace}/form`);
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(`${ITEMS}/${id}`);
  }

  reorderPhotos(id: string, photoIds: string[]): Observable<void> {
    return this.http.put<void>(`${ITEMS}/${id}/photos/order`, { photoIds });
  }
}
