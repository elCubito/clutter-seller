import { httpResource } from '@angular/common/http';
import { effect } from '@angular/core';

const INTERVAL_MS = 3000;

/** Keeps reloading a resource for as long as its value meets the condition. Call in an injection context. */
export function reloadWhile<T>(
  resource: ReturnType<typeof httpResource<T>>,
  condition: (value: T) => boolean,
): void {
  // Runs again after every reload, because each one replaces the value.
  effect((onCleanup) => {
    if (resource.hasValue() && condition(resource.value() as T)) {
      const timer = setTimeout(() => resource.reload(), INTERVAL_MS);
      onCleanup(() => clearTimeout(timer));
    }
  });
}
