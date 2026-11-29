import { Routes } from '@angular/router';
import { roleGuard } from '../../core/guards/role.guard';

export const MONITORING_ROUTES: Routes = [
  {
    path: '',
    canActivate: [roleGuard],
    data: { roles: ['LOAN_OFFICER', 'APPROVER', 'ADMIN'] },
    loadComponent: () =>
      import('./pages/monitoring-dashboard/monitoring-dashboard.page').then(
        (m) => m.MonitoringDashboardPageComponent
      ),
  },
];
