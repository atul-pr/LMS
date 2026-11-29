import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: 'auth',
    loadChildren: () => import('./features/auth/auth.routes').then((m) => m.AUTH_ROUTES),
  },
  {
    path: 'customer',
    loadChildren: () => import('./features/customer/customer.routes').then((m) => m.CUSTOMER_ROUTES),
  },
  {
    path: 'origination',
    loadChildren: () => import('./features/origination/origination.routes').then((m) => m.ORIGINATION_ROUTES),
  },
  {
    path: 'loan',
    loadChildren: () => import('./features/loan/loan.routes').then((m) => m.LOAN_ROUTES),
  },
  {
    path: 'monitoring',
    loadChildren: () => import('./features/monitoring/monitoring.routes').then((m) => m.MONITORING_ROUTES),
  },
];
