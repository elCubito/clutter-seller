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

export interface ItemSummary {
  id: string;
  status: ItemStatus;
  note: string | null;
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

export interface ItemDetails {
  id: string;
  status: ItemStatus;
  note: string | null;
  createdAt: string;
  updatedAt: string;
  photos: Photo[];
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

  create(photos: File[], note: string): Observable<ItemDetails> {
    const form = new FormData();
    photos.forEach((photo) => form.append('photos', photo));
    form.append('note', note);
    return this.http.post<ItemDetails>(ITEMS, form);
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(`${ITEMS}/${id}`);
  }

  reorderPhotos(id: string, photoIds: string[]): Observable<void> {
    return this.http.put<void>(`${ITEMS}/${id}/photos/order`, { photoIds });
  }
}
