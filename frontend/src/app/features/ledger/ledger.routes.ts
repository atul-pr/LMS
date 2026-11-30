import { Routes } from '@angular/router';
import { roleGuard } from '../../core/guards/role.guard';

export const LEDGER_ROUTES: Routes = [
  {
    path: '',
    canActivate: [roleGuard],
    data: { roles: ['APPROVER', 'ADMIN'] },
    loadComponent: () =>
      import('./pages/general-ledger/general-ledger.page').then(
        (m) => m.GeneralLedgerPageComponent
      ),
  },
];
