import { HttpContextToken, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { catchError, throwError } from 'rxjs';
import { ApiErrorResponse } from '../auth/auth.models';

/**
 * Set on an HttpRequest context when the caller handles displaying errors itself.
 */
export const SKIP_ERROR_TOAST = new HttpContextToken<boolean>(() => false);

function extractErrorMessage(error: HttpErrorResponse): string {
  if (error.status === 0) {
    return 'Unable to reach the server. Check your connection and try again.';
  }

  const payload = error.error as ApiErrorResponse | string | null | undefined;
  if (payload && typeof payload === 'object') {
    if (payload.fieldErrors) {
      const firstFieldError = Object.values(payload.fieldErrors).find(
        (msg) => typeof msg === 'string' && msg.trim().length > 0
      );
      if (firstFieldError) {
        return firstFieldError;
      }
    }
    if (typeof payload.message === 'string' && payload.message.trim().length > 0) {
      return payload.message;
    }
  }

  if (typeof payload === 'string' && payload.trim().length > 0) {
    return payload.trim();
  }

  switch (error.status) {
    case 400:
      return 'Invalid request. Please check your input and try again.';
    case 401:
      return 'Authentication required or session expired. Please sign in again.';
    case 403:
      return 'Access denied: you are not permitted to perform this action.';
    case 404:
      return 'The requested record could not be found.';
    case 409:
      return 'Conflict: this record was modified or cannot change state right now.';
    case 422:
      return 'Unprocessable request: idempotency key conflict or invalid payload.';
    case 423:
      return 'Account is temporarily locked due to failed sign-in attempts.';
    case 429: {
      const retryAfter = error.headers?.get('Retry-After');
      return retryAfter
        ? `Too many requests. Please wait ${retryAfter} seconds and try again.`
        : 'Too many requests. Please wait a moment and try again.';
    }
    default:
      if (error.status >= 500) {
        return 'A server error occurred. Please try again shortly.';
      }
      return `Request failed (${error.status})`;
  }
}

/**
 * Displays consistent backend error details in a Material snackbar and rethrows the error.
 */
export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  if (req.context.get(SKIP_ERROR_TOAST)) {
    return next(req);
  }

  const snackBar = inject(MatSnackBar);

  return next(req).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse) {
        snackBar.open(extractErrorMessage(error), 'Dismiss', {
          duration: 5000,
          horizontalPosition: 'end',
          verticalPosition: 'top',
        });
      }
      return throwError(() => error);
    })
  );
};
