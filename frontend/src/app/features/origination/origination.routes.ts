import { Routes } from '@angular/router';
import { roleGuard } from '../../core/guards/role.guard';

export const ORIGINATION_ROUTES: Routes = [
  {
    path: 'apply',
    canActivate: [roleGuard],
    data: { roles: ['CUSTOMER'] },
    loadComponent: () =>
      import('./pages/loan-apply/loan-apply.page').then((m) => m.LoanApplyPageComponent),
  },
  {
    path: 'applications',
    canActivate: [roleGuard],
    data: { roles: ['CUSTOMER'] },
    loadComponent: () =>
      import('./pages/my-applications/my-applications.page').then(
        (m) => m.MyApplicationsPageComponent
      ),
  },
  {
    path: '',
    pathMatch: 'full',
    redirectTo: 'applications',
  },
];
