import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';
import { roleGuard } from './core/guards/role.guard';

export const routes: Routes = [
  {
    path: 'auth',
    loadChildren: () => import('./features/auth/auth.routes').then((m) => m.AUTH_ROUTES),
  },
  {
    path: 'customer',
    canActivate: [authGuard, roleGuard],
    data: { roles: ['CUSTOMER', 'LOAN_OFFICER', 'ADMIN'] },
    loadChildren: () => import('./features/customer/customer.routes').then((m) => m.CUSTOMER_ROUTES),
  },
  {
    path: 'origination',
    canActivate: [authGuard, roleGuard],
    data: { roles: ['CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN'] },
    loadChildren: () => import('./features/origination/origination.routes').then((m) => m.ORIGINATION_ROUTES),
  },
  {
    path: 'loan',
    canActivate: [authGuard, roleGuard],
    data: { roles: ['CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN'] },
    loadChildren: () => import('./features/loan/loan.routes').then((m) => m.LOAN_ROUTES),
  },
  {
    path: 'monitoring',
    canActivate: [authGuard, roleGuard],
    data: { roles: ['LOAN_OFFICER', 'APPROVER', 'ADMIN'] },
    loadChildren: () => import('./features/monitoring/monitoring.routes').then((m) => m.MONITORING_ROUTES),
  },
];
