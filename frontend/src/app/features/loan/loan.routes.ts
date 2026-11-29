import { Routes } from '@angular/router';
import { roleGuard } from '../../core/guards/role.guard';

export const LOAN_ROUTES: Routes = [
  {
    path: 'accounts/:id',
    canActivate: [roleGuard],
    data: { roles: ['CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN'] },
    loadComponent: () =>
      import('./pages/loan-account/loan-account.page').then((m) => m.LoanAccountPageComponent),
  },
  {
    path: 'approver-home',
    canActivate: [roleGuard],
    data: { roles: ['APPROVER'] },
    loadComponent: () =>
      import('./pages/approver-home/approver-home.page').then(
        (m) => m.ApproverHomePageComponent
      ),
  },
];
