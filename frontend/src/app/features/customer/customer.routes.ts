import { Routes } from '@angular/router';
import { roleGuard } from '../../core/guards/role.guard';

export const CUSTOMER_ROUTES: Routes = [
  {
    path: 'profile',
    canActivate: [roleGuard],
    data: { roles: ['CUSTOMER'] },
    loadComponent: () =>
      import('./pages/customer-profile/customer-profile.page').then(
        (m) => m.CustomerProfilePageComponent
      ),
  },
  {
    path: '',
    pathMatch: 'full',
    redirectTo: 'profile',
  },
];
