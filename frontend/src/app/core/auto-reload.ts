import { HttpResourceRef } from '@angular/common/http';
import { effect } from '@angular/core';

const DELAY_AFTER_ERROR_MS = 10_000;

/**
 * Keeps reloading a resource for as long as `delay` returns a number of milliseconds for its value. A failed reload
 * does not end it, because the server may only be restarting. Call in an injection context.
 */
export function autoReload<T>(
  resource: HttpResourceRef<T | undefined>,
  delay: (value: T) => number | null,
): void {
  let active = false;
  // Runs whenever loading starts or ends.
  effect((onCleanup) => {
    if (resource.isLoading()) {
      return;
    }
    let next: number | null = null;
    if (resource.hasValue()) {
      next = delay(resource.value() as T);
      active = next !== null;
    } else if (active && resource.statusCode() !== 404) {
      next = DELAY_AFTER_ERROR_MS;
    }
    if (next !== null) {
      const timer = setTimeout(() => resource.reload(), next);
      onCleanup(() => clearTimeout(timer));
    }
  });
}
