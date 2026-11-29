import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  vus: __ENV.K6_VUS ? Number(__ENV.K6_VUS) : 10,
  duration: __ENV.K6_DURATION || '30s',
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<300'],
  },
};

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const LOGIN_EMAIL = __ENV.LOGIN_EMAIL || 'customer@truedue.test';
const LOGIN_PASSWORD = __ENV.LOGIN_PASSWORD || 'TrueDueDemo!2026';
const LOAN_ACCOUNT_ID = __ENV.LOAN_ACCOUNT_ID || '1';
const USE_CURSOR = __ENV.USE_CURSOR !== 'false';

export default function () {
  // 1. Login
  const loginRes = http.post(
    `${BASE_URL}/api/auth/login`,
    JSON.stringify({ email: LOGIN_EMAIL, password: LOGIN_PASSWORD }),
    { headers: { 'Content-Type': 'application/json' } }
  );
  check(loginRes, { 'login 200': (r) => r.status === 200 });
  const token = loginRes.json('accessToken');
  const authHeaders = {
    Authorization: `Bearer ${token}`,
    'Content-Type': 'application/json',
  };

  // 2. Loan list (keyset cursor vs deep offset toggle via USE_CURSOR env var)
  const listUrl = USE_CURSOR
    ? `${BASE_URL}/api/loan-accounts/cursor?size=20`
    : `${BASE_URL}/api/loan-accounts?page=4000&size=20`;
  const listRes = http.get(listUrl, { headers: authHeaders });
  check(listRes, { 'list 200': (r) => r.status === 200 });

  // 3. Repayment with unique Idempotency-Key per iteration attempt
  const idempotencyKey = `k6-${__VU}-${__ITER}-${Date.now()}`;
  const repayRes = http.post(
    `${BASE_URL}/api/loan-accounts/${LOAN_ACCOUNT_ID}/repayments`,
    JSON.stringify({ amount: 1.00, paymentMethod: 'UPI' }),
    {
      headers: {
        ...authHeaders,
        'Idempotency-Key': idempotencyKey,
      },
    }
  );
  check(repayRes, {
    'repayment accepted or completed': (r) => r.status === 201 || r.status === 200,
  });

  sleep(0.2);
}
