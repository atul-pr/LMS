import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { catchError, throwError } from 'rxjs';
import { ApiErrorResponse } from '../auth/auth.models';

function extractErrorMessage(error: HttpErrorResponse): string {
  if (error.status === 0) {
    return 'Unable to reach the server. Check your connection and try again.';
  }

  const payload = error.error as ApiErrorResponse | string | null | undefined;
  if (payload && typeof payload === 'object') {
    if (payload.fieldErrors) {
      const firstFieldError = Object.values(payload.fieldErrors)[0];
      if (firstFieldError) {
        return firstFieldError;
      }
    }
    if (payload.message) {
      return payload.message;
    }
  }

  if (typeof payload === 'string' && payload.trim().length > 0) {
    return payload;
  }

  if (error.status === 403) {
    return 'Access denied: you are not permitted to perform this action.';
  }
  if (error.status === 409) {
    return 'Conflict: this record was modified or cannot change state right now.';
  }
  if (error.status === 422) {
    return 'Unprocessable request: idempotency key conflict or invalid payload.';
  }

  return `Request failed (${error.status})`;
}

/**
 * Displays backend error details in a Material snackbar and rethrows the error.
 */
export const errorInterceptor: HttpInterceptorFn = (req, next) => {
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
