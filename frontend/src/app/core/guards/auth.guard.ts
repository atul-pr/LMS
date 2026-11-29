import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { TokenStorageService } from '../auth/token-storage.service';

/**
 * Allows route activation only for authenticated sessions, hydrating user state if needed.
 */
export const authGuard: CanActivateFn = (_route, state) => {
  const authService = inject(AuthService);
  const tokenStorage = inject(TokenStorageService);
  const router = inject(Router);

  const loginTree = router.createUrlTree(['/auth/login'], {
    queryParams: state.url && state.url !== '/' ? { returnUrl: state.url } : undefined,
  });

  if (authService.currentUser()) {
    return true;
  }

  if (!tokenStorage.getAccessToken()) {
    return loginTree;
  }

  return authService.loadCurrentUser().pipe(map((user) => (user ? true : loginTree)));
};
