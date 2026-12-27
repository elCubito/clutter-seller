import { HttpInterceptorFn } from '@angular/common/http';

/**
 * The backend accepts changes only with this header, as a protection against CSRF. The value is deliberately not
 * the usual "XMLHttpRequest", for which Spring Security omits the challenge that makes a browser ask for a password.
 */
export const requestedWithInterceptor: HttpInterceptorFn = (request, next) =>
  next(request.clone({ setHeaders: { 'X-Requested-With': 'clutter-seller' } }));
