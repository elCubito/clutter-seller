import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { Observable } from 'rxjs';
import { CloseReason, ItemStatus, Marketplace } from './items-api';

export type ListingTab = 'ACTIVE' | 'TO_CLOSE' | 'CLOSED';

export interface ListingEntry {
  itemId: string;
  itemStatus: ItemStatus;
  title: string;
  price: number | null;
  mainPhotoId: string | null;
  marketplace: Marketplace;
  view: ListingTab;
  url: string;
  listedAt: string;
  days: number;
  expiry: 'SOON' | 'EXPIRED' | null;
  closedAt: string | null;
  closeReason: CloseReason | null;
  soldPrice: number | null;
}

export interface ListingOverview {
  counts: Record<ListingTab, number>;
  listings: ListingEntry[];
}

export interface ListingFilter {
  view: ListingTab;
  marketplace: Marketplace | '';
  title: string;
}

/** What the user has done with a listing on the marketplace. */
export type ListingAction =
  | { type: 'sale'; price: number | null }
  | { type: 'undo-sale' }
  | { type: 'closure'; reason: 'EXPIRED' | 'WITHDRAWN' }
  | { type: 'resumption'; url: string }
  | { type: 'url'; url: string };

/** Client of the backend's REST API for listings that have been published. */
@Service()
export class ListingsApi {
  private readonly http = inject(HttpClient);

  /**
   * Call in an injection context; loads again when the filter or the revision changes. Unlike `reload()`, a new
   * revision also replaces a request in progress, whose answer may already be outdated.
   */
  overview(filter: () => ListingFilter, revision: () => number) {
    return httpResource<ListingOverview>(() => {
      revision();
      const { view, marketplace, title } = filter();
      return { url: '/api/listings', params: { view, title, ...(marketplace && { marketplace }) } };
    });
  }

  record(
    { itemId, marketplace }: Pick<ListingEntry, 'itemId' | 'marketplace'>,
    action: ListingAction,
  ): Observable<void> {
    const listing = `/api/items/${itemId}/listings/${marketplace}`;
    switch (action.type) {
      case 'sale':
        return this.http.post<void>(`${listing}/sale`, { price: action.price });
      case 'undo-sale':
        return this.http.delete<void>(`${listing}/sale`);
      case 'closure':
        return this.http.post<void>(`${listing}/closure`, { reason: action.reason });
      case 'resumption':
        return this.http.post<void>(`${listing}/resumption`, { url: action.url });
      case 'url':
        return this.http.put<void>(`${listing}/url`, { url: action.url });
    }
  }
}
