import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';
import { roleHomeRedirectGuard } from './core/guards/role-home-redirect.guard';
import { roleGuard } from './core/guards/role.guard';

export const routes: Routes = [
  {
    path: 'auth',
    loadChildren: () => import('./features/auth/auth.routes').then((m) => m.AUTH_ROUTES),
  },
  {
    path: '403',
    loadComponent: () =>
      import('./shared/components/forbidden-page/forbidden-page.component').then(
        (m) => m.ForbiddenPageComponent
      ),
  },
  {
    path: '',
    loadComponent: () =>
      import('./layouts/main-layout/main-layout.component').then((m) => m.MainLayoutComponent),
    canActivate: [authGuard],
    children: [
      {
        path: '',
        pathMatch: 'full',
        canActivate: [roleHomeRedirectGuard],
        children: [],
      },
      {
        path: 'home/customer',
        canActivate: [roleGuard],
        data: { roles: ['CUSTOMER'] },
        loadComponent: () =>
          import('./features/customer/pages/customer-home/customer-home.page').then(
            (m) => m.CustomerHomePageComponent
          ),
      },
      {
        path: 'home/officer',
        canActivate: [roleGuard],
        data: { roles: ['LOAN_OFFICER'] },
        loadComponent: () =>
          import('./features/origination/pages/officer-home/officer-home.page').then(
            (m) => m.LoanOfficerHomePageComponent
          ),
      },
      {
        path: 'home/approver',
        canActivate: [roleGuard],
        data: { roles: ['APPROVER'] },
        loadComponent: () =>
          import('./features/loan/pages/approver-home/approver-home.page').then(
            (m) => m.ApproverHomePageComponent
          ),
      },
      {
        path: 'home/admin',
        canActivate: [roleGuard],
        data: { roles: ['ADMIN'] },
        loadComponent: () =>
          import('./features/monitoring/pages/admin-home/admin-home.page').then(
            (m) => m.AdminHomePageComponent
          ),
      },
      {
        path: 'customer',
        canActivate: [roleGuard],
        data: { roles: ['CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN'] },
        loadChildren: () =>
          import('./features/customer/customer.routes').then((m) => m.CUSTOMER_ROUTES),
      },
      {
        path: 'origination',
        canActivate: [roleGuard],
        data: { roles: ['CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN'] },
        loadChildren: () =>
          import('./features/origination/origination.routes').then((m) => m.ORIGINATION_ROUTES),
      },
      {
        path: 'loan',
        canActivate: [roleGuard],
        data: { roles: ['CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN'] },
        loadChildren: () =>
          import('./features/loan/loan.routes').then((m) => m.LOAN_ROUTES),
      },
      {
        path: 'monitoring',
        canActivate: [roleGuard],
        data: { roles: ['LOAN_OFFICER', 'APPROVER', 'ADMIN'] },
        loadChildren: () =>
          import('./features/monitoring/monitoring.routes').then((m) => m.MONITORING_ROUTES),
      },
      {
        path: 'ledger',
        canActivate: [roleGuard],
        data: { roles: ['APPROVER', 'ADMIN'] },
        loadChildren: () =>
          import('./features/ledger/ledger.routes').then((m) => m.LEDGER_ROUTES),
      },
      {
        path: 'admin',
        canActivate: [roleGuard],
        data: { roles: ['ADMIN'] },
        loadChildren: () =>
          import('./features/admin/admin.routes').then((m) => m.ADMIN_ROUTES),
      },
    ],
  },
  {
    path: '**',
    redirectTo: 'auth/login',
  },
];
