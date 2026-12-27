import { HttpInterceptorFn } from '@angular/common/http';

/** The backend accepts changes only with this header, as a protection against CSRF. */
export const requestedWithInterceptor: HttpInterceptorFn = (request, next) =>
  next(request.clone({ setHeaders: { 'X-Requested-With': 'XMLHttpRequest' } }));
