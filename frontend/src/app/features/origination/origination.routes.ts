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
    path: 'applications/:id',
    canActivate: [roleGuard],
    data: { roles: ['CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN'] },
    loadComponent: () =>
      import('./pages/application-detail/application-detail.page').then(
        (m) => m.ApplicationDetailPageComponent
      ),
  },
  {
    path: 'officer/queue',
    canActivate: [roleGuard],
    data: { roles: ['LOAN_OFFICER'] },
    loadComponent: () =>
      import('./pages/officer-queue/officer-queue.page').then((m) => m.OfficerQueuePageComponent),
  },
  {
    path: 'officer/applications/:id',
    canActivate: [roleGuard],
    data: { roles: ['LOAN_OFFICER'] },
    loadComponent: () =>
      import('./pages/application-detail/application-detail.page').then(
        (m) => m.ApplicationDetailPageComponent
      ),
  },
  {
    path: 'approver/queue',
    canActivate: [roleGuard],
    data: { roles: ['APPROVER'] },
    loadComponent: () =>
      import('./pages/approver-queue/approver-queue.page').then(
        (m) => m.ApproverQueuePageComponent
      ),
  },
  {
    path: '',
    pathMatch: 'full',
    redirectTo: 'applications',
  },
];
