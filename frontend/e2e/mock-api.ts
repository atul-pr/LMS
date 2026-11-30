import { Page, Route } from '@playwright/test';

interface StoredApplication {
  id: number;
  applicationNumber: string;
  customerId: number;
  productId: number;
  productCode: string;
  productName: string;
  requestedAmount: number;
  tenureMonths: number;
  proposedInterestRate: number;
  purpose: string;
  status: 'DRAFT' | 'SUBMITTED' | 'UNDER_REVIEW' | 'APPROVED' | 'REJECTED' | 'DISBURSED';
  reviewedBy: number | null;
  reviewerId: number | null;
  approverId: number | null;
  kycResult: string | null;
  creditScore: number | null;
  rejectionReason: string | null;
  submittedAt: string | null;
  decidedAt: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/**
 * Installs a stateful in-memory API interceptor for standalone Playwright runs
 * when E2E_LIVE_API is not enabled.
 */
export async function installMockLmsApi(page: Page): Promise<void> {
  const users: Record<string, { id: number; email: string; fullName: string; roles: string[] }> = {
    'customer@truedue.test': {
      id: 101,
      email: 'customer@truedue.test',
      fullName: 'Aarav Sharma (Demo Customer)',
      roles: ['CUSTOMER'],
    },
    'officer@truedue.test': {
      id: 201,
      email: 'officer@truedue.test',
      fullName: 'Priya Nair (Demo Loan Officer)',
      roles: ['LOAN_OFFICER'],
    },
    'approver@truedue.test': {
      id: 301,
      email: 'approver@truedue.test',
      fullName: 'Rohan Verma (Demo Approver)',
      roles: ['APPROVER'],
    },
    'admin@truedue.test': {
      id: 401,
      email: 'admin@truedue.test',
      fullName: 'Meera Iyer (Demo Admin)',
      roles: ['ADMIN'],
    },
  };

  let currentUser = users['customer@truedue.test'];
  let customerProfile: Record<string, unknown> | null = null;
  const applications: StoredApplication[] = [];
  const histories = new Map<number, Array<Record<string, unknown>>>();
  let loanAccount: Record<string, unknown> | null = null;
  let schedule: Array<Record<string, unknown>> = [];
  const repayments: Array<Record<string, unknown>> = [];

  const json = (route: Route, body: unknown, status = 200) =>
    route.fulfill({
      status,
      contentType: 'application/json',
      body: JSON.stringify(body),
    });

  await page.route('**/api/**', async (route) => {
    const req = route.request();
    const url = new URL(req.url());
    const path = url.pathname;
    const method = req.method();
    const now = '2026-12-01T00:00:00Z';

    if (path === '/api/auth/login' && method === 'POST') {
      const payload = req.postDataJSON() as { email: string };
      currentUser = users[payload.email] ?? users['customer@truedue.test'];
      return json(route, {
        tokenType: 'Bearer',
        accessToken: `mock-access-${currentUser.id}`,
        expiresAt: '2026-12-02T00:00:00Z',
        refreshToken: `mock-refresh-${currentUser.id}`,
        refreshExpiresAt: '2026-12-08T00:00:00Z',
        user: { ...currentUser, status: 'ACTIVE', createdAt: now },
      });
    }

    if (path === '/api/auth/logout' && method === 'POST') {
      return route.fulfill({ status: 204 });
    }

    if (path === '/api/auth/me' && method === 'GET') {
      return json(route, { ...currentUser, status: 'ACTIVE', createdAt: now });
    }

    if (path === '/api/customers/me' && method === 'GET') {
      if (!customerProfile) {
        return json(route, { code: 'NOT_FOUND', message: 'Customer profile not created yet' }, 404);
      }
      return json(route, customerProfile);
    }

    if ((path === '/api/customers/me' || path === '/api/customers') && method === 'POST') {
      const payload = req.postDataJSON() as Record<string, unknown>;
      customerProfile = {
        id: 11,
        userId: currentUser.id,
        fullName: payload['fullName'],
        email: payload['email'],
        phone: payload['phone'],
        nationalIdMasked: payload['nationalIdMasked'],
        dateOfBirth: payload['dateOfBirth'],
        kycStatus: 'PENDING',
        creditScore: null,
        monthlyIncome: payload['monthlyIncome'],
        createdAt: now,
        updatedAt: now,
      };
      return json(route, customerProfile, 201);
    }

    if (path === '/api/loan-products' && method === 'GET') {
      return json(route, [
        {
          id: 1,
          code: 'PL-STD',
          name: 'Personal Loan Standard',
          minAmount: 10000,
          maxAmount: 500000,
          interestRate: 12.5,
          processingFeePercent: 1.5,
          minTenureMonths: 6,
          maxTenureMonths: 60,
          status: 'ACTIVE',
          createdAt: now,
        },
      ]);
    }

    if (path === '/api/loan-applications' && method === 'POST') {
      const payload = req.postDataJSON() as {
        productId: number;
        requestedAmount: number;
        tenureMonths: number;
        purpose: string;
      };
      const id = applications.length + 1;
      const created: StoredApplication = {
        id,
        applicationNumber: `APP-000${id}`,
        customerId: 11,
        productId: payload.productId,
        productCode: 'PL-STD',
        productName: 'Personal Loan Standard',
        requestedAmount: payload.requestedAmount,
        tenureMonths: payload.tenureMonths,
        proposedInterestRate: 12.5,
        purpose: payload.purpose,
        status: 'DRAFT',
        reviewedBy: null,
        reviewerId: null,
        approverId: null,
        kycResult: null,
        creditScore: null,
        rejectionReason: null,
        submittedAt: null,
        decidedAt: null,
        version: 1,
        createdAt: now,
        updatedAt: now,
      };
      applications.push(created);
      histories.set(id, []);
      return json(route, created, 201);
    }

    if (path === '/api/loan-applications' && method === 'GET') {
      const statusParam = url.searchParams.get('status');
      const filtered = statusParam ? applications.filter((a) => a.status === statusParam) : applications;
      return json(route, {
        content: filtered,
        page: 0,
        size: 20,
        totalElements: filtered.length,
        totalPages: 1,
        first: true,
        last: true,
      });
    }

    const appActionMatch = path.match(/^\/api\/loan-applications\/(\d+)(?:\/(submit|start-review|approve))?$/);
    if (appActionMatch) {
      const id = Number(appActionMatch[1]);
      const action = appActionMatch[2];
      const app = applications.find((a) => a.id === id);
      if (!app) {
        return json(route, { code: 'NOT_FOUND', message: 'Application not found' }, 404);
      }
      if (!action && method === 'GET') {
        return json(route, app);
      }
      if (action === 'submit' && method === 'POST') {
        app.status = 'SUBMITTED';
        app.submittedAt = now;
        histories.get(id)?.push({
          id: 1,
          actorUserId: 101,
          entityType: 'LOAN_APPLICATION',
          entityId: id,
          action: 'SUBMIT',
          oldValue: 'DRAFT',
          newValue: 'SUBMITTED',
          createdAt: now,
        });
        return json(route, app);
      }
      if (action === 'start-review' && method === 'POST') {
        app.status = 'UNDER_REVIEW';
        app.reviewerId = 201;
        app.kycResult = 'VERIFIED';
        app.creditScore = 780;
        histories.get(id)?.push({
          id: 2,
          actorUserId: 201,
          entityType: 'LOAN_APPLICATION',
          entityId: id,
          action: 'START_REVIEW',
          oldValue: 'SUBMITTED',
          newValue: 'UNDER_REVIEW',
          createdAt: now,
        });
        return json(route, app);
      }
      if (action === 'approve' && method === 'POST') {
        app.status = 'APPROVED';
        app.approverId = 301;
        app.decidedAt = now;
        histories.get(id)?.push({
          id: 3,
          actorUserId: 301,
          entityType: 'LOAN_APPLICATION',
          entityId: id,
          action: 'APPROVE',
          oldValue: 'UNDER_REVIEW',
          newValue: 'APPROVED',
          createdAt: now,
        });
        return json(route, app);
      }
    }

    const historyMatch = path.match(/^\/api\/(?:applications|loan-applications)\/(\d+)\/history$/);
    if (historyMatch && method === 'GET') {
      return json(route, histories.get(Number(historyMatch[1])) ?? []);
    }

    const disburseMatch = path.match(/^\/api\/applications\/(\d+)\/disburse$/);
    if (disburseMatch && method === 'POST') {
      const appId = Number(disburseMatch[1]);
      const app = applications.find((a) => a.id === appId);
      if (app) {
        app.status = 'DISBURSED';
      }
      const principal = app?.requestedAmount ?? 50000;
      const tenure = app?.tenureMonths ?? 12;
      loanAccount = {
        id: 77,
        accountNumber: 'LN-E2E0077',
        applicationId: appId,
        customerId: 11,
        productId: 1,
        principalAmount: principal,
        interestRate: 12.5,
        tenureMonths: tenure,
        outstandingPrincipal: principal,
        outstandingInterest: 3450,
        accruedPenalty: 0,
        dpd: 0,
        classification: 'STANDARD',
        status: 'ACTIVE',
        disbursedAt: now,
        nextDueDate: '2027-01-01',
        closedAt: null,
        version: 1,
        createdAt: now,
        updatedAt: now,
      };
      schedule = Array.from({ length: tenure }, (_, idx) => ({
        id: idx + 1,
        installmentNumber: idx + 1,
        dueDate: `2027-${String((idx % 12) + 1).padStart(2, '0')}-01`,
        principalDue: Number((principal / tenure).toFixed(2)),
        interestDue: 287.5,
        totalDue: Number((principal / tenure + 287.5).toFixed(2)),
        principalPaid: 0,
        interestPaid: 0,
        status: 'PENDING',
        paidAt: null,
      }));
      return json(route, loanAccount, 201);
    }

    if (path === '/api/loan-accounts/77' && method === 'GET') {
      return json(route, loanAccount);
    }
    if (path === '/api/loan-accounts/77/schedule' && method === 'GET') {
      return json(route, schedule);
    }
    if (path === '/api/loan-accounts/77/repayments' && method === 'GET') {
      return json(route, repayments);
    }
    if (path === '/api/loan-accounts/77/repayments' && method === 'POST') {
      const body = req.postDataJSON() as { amount: number; paymentMethod: string; mode?: string };
      const principalPaid = Number((body.amount * 0.85).toFixed(2));
      const interestPaid = Number((body.amount - principalPaid).toFixed(2));
      if (loanAccount) {
        loanAccount['outstandingPrincipal'] = Math.max(
          0,
          Number(((loanAccount['outstandingPrincipal'] as number) - principalPaid).toFixed(2))
        );
        loanAccount['outstandingInterest'] = Math.max(
          0,
          Number(((loanAccount['outstandingInterest'] as number) - interestPaid).toFixed(2))
        );
      }
      if (schedule[0]) {
        schedule[0]['principalPaid'] = principalPaid;
        schedule[0]['interestPaid'] = interestPaid;
        schedule[0]['status'] = 'PAID';
      }
      const createdRepayment = {
        id: repayments.length + 1,
        loanAccountId: 77,
        amount: body.amount,
        principalComponent: principalPaid,
        interestComponent: interestPaid,
        penaltyComponent: 0,
        mode: body.mode ?? 'REGULAR',
        paymentReference: `PAY-E2E-00${repayments.length + 1}`,
        paymentMethod: body.paymentMethod,
        status: 'COMPLETED',
        outstandingPrincipal: loanAccount?.['outstandingPrincipal'] ?? 0,
        outstandingInterest: loanAccount?.['outstandingInterest'] ?? 0,
        accruedPenalty: 0,
        accountStatus: 'ACTIVE',
        paidAt: now,
      };
      repayments.push(createdRepayment);
      return json(route, createdRepayment, 201);
    }

    if (path === '/api/monitoring/summary' && method === 'GET') {
      return json(route, {
        totalAccounts: 1,
        totalOutstanding: loanAccount?.['outstandingPrincipal'] ?? 45750,
        overdueAmount: 0,
        npaCount: 0,
        npaPercentage: 0,
      });
    }
    if (path === '/api/monitoring/buckets' && method === 'GET') {
      return json(route, [
        { bucket: 'STANDARD', count: 1, totalOutstanding: loanAccount?.['outstandingPrincipal'] ?? 45750 },
        { bucket: 'SMA_0', count: 0, totalOutstanding: 0 },
        { bucket: 'SMA_1', count: 0, totalOutstanding: 0 },
        { bucket: 'SMA_2', count: 0, totalOutstanding: 0 },
        { bucket: 'NPA', count: 0, totalOutstanding: 0 },
      ]);
    }
    if (path === '/api/monitoring/risky-accounts' && method === 'GET') {
      return json(route, {
        content: [],
        page: 0,
        size: 10,
        totalElements: 0,
        totalPages: 0,
        first: true,
        last: true,
      });
    }

    return json(route, { code: 'UNMOCKED_ROUTE', message: `${method} ${path}` }, 404);
  });
}
