import { Routes } from '@angular/router';
import { routes } from './app.routes';
import { ADMIN_ROUTES } from './features/admin/admin.routes';
import { AUTH_ROUTES } from './features/auth/auth.routes';
import { CUSTOMER_ROUTES } from './features/customer/customer.routes';
import { LEDGER_ROUTES } from './features/ledger/ledger.routes';
import { LOAN_ROUTES } from './features/loan/loan.routes';
import { MONITORING_ROUTES } from './features/monitoring/monitoring.routes';
import { ORIGINATION_ROUTES } from './features/origination/origination.routes';

function collectEagerComponentRoutes(routeList: Routes, prefix = ''): string[] {
  const eager: string[] = [];
  for (const route of routeList) {
    const fullPath = `${prefix}/${route.path ?? ''}`.replace(/\/+/g, '/');
    if (route.component) {
      eager.push(fullPath);
    }
    if (route.children) {
      eager.push(...collectEagerComponentRoutes(route.children, fullPath));
    }
  }
  return eager;
}

describe('Lazy Route Configuration', () => {
  it('uses lazy loadChildren/loadComponent on all app and feature routes', () => {
    expect(collectEagerComponentRoutes(routes)).toEqual([]);
    expect(collectEagerComponentRoutes(AUTH_ROUTES)).toEqual([]);
    expect(collectEagerComponentRoutes(CUSTOMER_ROUTES)).toEqual([]);
    expect(collectEagerComponentRoutes(ORIGINATION_ROUTES)).toEqual([]);
    expect(collectEagerComponentRoutes(LOAN_ROUTES)).toEqual([]);
    expect(collectEagerComponentRoutes(MONITORING_ROUTES)).toEqual([]);
    expect(collectEagerComponentRoutes(LEDGER_ROUTES)).toEqual([]);
    expect(collectEagerComponentRoutes(ADMIN_ROUTES)).toEqual([]);
  });

  it('registers lazy feature loaders for every domain module', () => {
    const featurePaths = ['auth', 'customer', 'origination', 'loan', 'monitoring', 'ledger', 'admin'];
    const shell = routes.find((route) => route.path === '');
    const allTopAndShellRoutes = [...routes, ...(shell?.children ?? [])];

    for (const path of featurePaths) {
      const match = allTopAndShellRoutes.find((route) => route.path === path);
      expect(match?.loadChildren).toBeTypeOf('function');
    }
  });
});
