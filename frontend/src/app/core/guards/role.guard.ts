import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import { RoleName } from '../auth/auth.models';
import { AuthService } from '../auth/auth.service';

/**
 * Restricts route activation to users holding at least one role declared in route data['roles'].
 */
export const roleGuard: CanActivateFn = (route) => {
  const authService = inject(AuthService);
  const router = inject(Router);
  const allowedRoles = route.data?.['roles'] as readonly RoleName[] | undefined;

  if (!allowedRoles || allowedRoles.length === 0) {
    return true;
  }

  if (authService.currentUser()) {
    return authService.hasAnyRole(allowedRoles) ? true : router.createUrlTree(['/403']);
  }

  return authService.loadCurrentUser().pipe(
    map((user) => {
      if (!user) {
        return router.createUrlTree(['/auth/login']);
      }
      return authService.hasAnyRole(allowedRoles) ? true : router.createUrlTree(['/403']);
    })
  );
};
