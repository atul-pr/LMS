import {
  HttpContextToken,
  HttpErrorResponse,
  HttpInterceptorFn,
  HttpRequest,
} from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, switchMap, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AuthService } from '../auth/auth.service';
import { TokenStorageService } from '../auth/token-storage.service';

const RETRY_ATTEMPTED = new HttpContextToken<boolean>(() => false);
const PUBLIC_AUTH_PATHS = [
  '/api/auth/login',
  '/api/auth/register',
  '/api/auth/refresh',
  '/api/auth/logout',
];

function isPublicAuthRequest(url: string): boolean {
  return PUBLIC_AUTH_PATHS.some((path) => url.includes(path));
}

function isBackendRequest(url: string): boolean {
  return (
    (environment.apiUrl.length > 0 && url.startsWith(environment.apiUrl)) ||
    url.startsWith('/api') ||
    url.startsWith('/actuator')
  );
}

function withBearerToken(req: HttpRequest<unknown>, token: string | null): HttpRequest<unknown> {
  if (!token || !isBackendRequest(req.url) || isPublicAuthRequest(req.url)) {
    return req;
  }
  return req.clone({
    setHeaders: {
      Authorization: `Bearer ${token}`,
    },
  });
}

/**
 * Attaches JWT access tokens and retries once after refreshing on HTTP 401.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const tokenStorage = inject(TokenStorageService);
  const authService = inject(AuthService);

  const authorizedReq = withBearerToken(req, tokenStorage.getAccessToken());

  return next(authorizedReq).pipe(
    catchError((error: unknown) => {
      if (
        !(error instanceof HttpErrorResponse) ||
        error.status !== 401 ||
        isPublicAuthRequest(req.url) ||
        !isBackendRequest(req.url)
      ) {
        return throwError(() => error);
      }

      if (req.context.get(RETRY_ATTEMPTED)) {
        authService.clearSessionAndRedirect();
        return throwError(() => error);
      }

      return authService.refresh().pipe(
        switchMap((authResponse) => {
          const retriedReq = req.clone({
            context: req.context.set(RETRY_ATTEMPTED, true),
            setHeaders: {
              Authorization: `Bearer ${authResponse.accessToken}`,
            },
          });
          return next(retriedReq);
        }),
        catchError((refreshError) => {
          authService.clearSessionAndRedirect();
          return throwError(() => refreshError);
        })
      );
    })
  );
};
