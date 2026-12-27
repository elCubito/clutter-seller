import { httpResource, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { autoReload } from './auto-reload';

describe('autoReload', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.runInInjectionContext(() => {
      const resource = httpResource<string>(() => '/status');
      autoReload(resource, (value) => (value === 'waiting' ? 3000 : null));
    });
  });

  afterEach(() => vi.useRealTimers());

  async function settle() {
    TestBed.inject(ApplicationRef).tick();
    await vi.advanceTimersByTimeAsync(0);
    TestBed.inject(ApplicationRef).tick();
  }

  /** Answers the expected request and lets the given time pass. */
  async function answer(respond: (request: ReturnType<typeof http.expectOne>) => void, ms: number) {
    await settle();
    respond(http.expectOne('/status'));
    await settle();
    await vi.advanceTimersByTimeAsync(ms);
    await settle();
  }

  it('reloads until the value is final, also when it does not change or a request fails', async () => {
    await answer((request) => request.flush('waiting'), 3000);
    await answer((request) => request.flush('waiting'), 3000);
    await answer((request) => request.error(new ProgressEvent('error')), 10_000);
    await answer((request) => request.flush('waiting'), 3000);
    await answer((request) => request.flush('done'), 600_000);

    http.expectNone('/status');
  });

  it('gives up when the thing is gone', async () => {
    await answer((request) => request.flush('waiting'), 3000);
    await answer((request) => request.flush('', { status: 404, statusText: 'Not Found' }), 600_000);

    http.expectNone('/status');
  });

  it('does not repeat a first request that fails', async () => {
    await answer((request) => request.error(new ProgressEvent('error')), 600_000);

    http.expectNone('/status');
  });
});
