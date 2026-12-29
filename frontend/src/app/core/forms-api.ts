import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { Observable } from 'rxjs';
import { FailureReason, FormStatus, Marketplace } from './items-api';

/** Why no further form is filled in. After a restart the browser waits for the user before it starts working. */
export type PauseReason = 'OWNER' | 'RESTART' | 'RATE_LIMITED' | 'LOGIN_REQUIRED' | 'UNAVAILABLE';

export interface FormEntry {
  itemId: string;
  title: string;
  price: number;
  mainPhotoId: string;
  marketplace: Marketplace;
  /** Link of the listing; null until it is recorded. */
  url: string | null;
  /** It may be online although the item is not to be offered there any more, e.g. sold elsewhere. */
  unwanted: boolean;
  status: FormStatus;
  failureReason: FailureReason | null;
  toCheck: string[];
}

export interface FormOverview {
  /** Marketplaces whose forms can be filled in where the server runs. */
  supported: Marketplace[];
  pause: PauseReason | null;
  /** How many items AI still works on before their forms can be filled in. */
  preparing: number;
  /** Items that cannot go on without a decision of the user. */
  toDecide: {
    itemId: string;
    title: string | null;
    note: string | null;
    mainPhotoId: string | null;
  }[];
  forms: FormEntry[];
}

/** The form changes without the user doing anything. */
export const isUnfinished = (status: FormStatus | null) =>
  status === 'QUEUED' || status === 'RUNNING';

/** Client of the backend's REST API for the queue of marketplace forms. */
@Service()
export class FormsApi {
  private readonly http = inject(HttpClient);

  /** Call in an injection context. */
  overview() {
    return httpResource<FormOverview>(() => '/api/forms');
  }

  /** Also stops the form that is being filled in. */
  pause(): Observable<void> {
    return this.http.post<void>('/api/forms/pause', null);
  }

  resume(): Observable<void> {
    return this.http.delete<void>('/api/forms/pause');
  }
}
