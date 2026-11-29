import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { TokenStorageService } from '../auth/token-storage.service';

/**
 * Resolves the active user and redirects '/' to the home route for their role.
 */
export const roleHomeRedirectGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const tokenStorage = inject(TokenStorageService);
  const router = inject(Router);

  if (authService.currentUser()) {
    return router.createUrlTree([authService.homeRouteForCurrentUser()]);
  }

  if (!tokenStorage.getAccessToken()) {
    return router.createUrlTree(['/auth/login']);
  }

  return authService
    .loadCurrentUser()
    .pipe(
      map((user) =>
        user
          ? router.createUrlTree([authService.homeRouteForRoles(user.roles)])
          : router.createUrlTree(['/auth/login'])
      )
    );
};
