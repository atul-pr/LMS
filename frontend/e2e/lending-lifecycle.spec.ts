import { expect, Page, test } from '@playwright/test';
import { installMockLmsApi } from './mock-api';

const USER_PASSWORD = process.env['E2E_USER_PASSWORD'] ?? 'TrueDueDemo!2026';

async function loginAs(page: Page, email: string): Promise<void> {
  await page.goto('/auth/login');
  await page.locator('input[formcontrolname="email"]').fill(email);
  await page.locator('input[formcontrolname="password"]').fill(USER_PASSWORD);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).not.toHaveURL(/\/auth\/login/);
}

async function logout(page: Page): Promise<void> {
  await page.getByRole('button', { name: /Sign out/i }).click();
  await expect(page).toHaveURL(/\/auth\/login/);
}

test('full lending UI workflow: login, apply, review, approve, disburse, repay, and monitoring chart', async ({
  page,
}) => {
  if (process.env['E2E_LIVE_API'] !== 'true') {
    await installMockLmsApi(page);
  }

  // 1. Customer logs in, ensures KYC profile exists, and submits a loan application.
  await loginAs(page, 'customer@truedue.test');
  await page.getByRole('link', { name: 'Customer Profile', exact: true }).click();
  await expect(page).toHaveURL(/\/customer\/profile/);

  const kycSaveBtn = page.getByRole('button', { name: 'Save KYC Profile' });
  if (await kycSaveBtn.isVisible({ timeout: 3000 }).catch(() => false)) {
    await page.locator('input[formcontrolname="phone"]').fill('+91-9876543210');
    await page.locator('input[formcontrolname="nationalIdMasked"]').fill('XXXX-XXXX-4321');
    await page.locator('input[formcontrolname="dateOfBirth"]').fill('1994-06-15');
    await page.locator('input[formcontrolname="monthlyIncome"]').fill('120000');
    await kycSaveBtn.click();
    await expect(page.getByText(/KYC Status:/)).toBeVisible();
  }

  await page.getByRole('link', { name: 'Apply for Loan', exact: true }).first().click();
  await expect(page).toHaveURL(/\/origination\/apply/);
  await page.locator('mat-select[formcontrolname="productId"]').click();
  await page.getByRole('option', { name: /Personal Loan Standard/i }).click();
  await page.locator('input[formcontrolname="requestedAmount"]').fill('50000');
  await page.locator('input[formcontrolname="tenureMonths"]').fill('12');
  await page.locator('textarea[formcontrolname="purpose"]').fill('Playwright E2E equipment purchase');
  await page.getByRole('button', { name: 'Submit Application' }).click();

  await expect(page).toHaveURL(/\/origination\/applications/);
  await expect(page.getByText('SUBMITTED').first()).toBeVisible();

  // 2. Loan Officer logs in, opens Review Queue, and starts review.
  await logout(page);
  await loginAs(page, 'officer@truedue.test');
  await page.getByRole('link', { name: 'Review Queue', exact: true }).click();
  await expect(page.getByText('Officer Review Queue')).toBeVisible();
  await page.getByRole('link', { name: 'Open' }).first().click();
  await page.getByRole('button', { name: 'Start Review' }).click();
  await expect(page.getByText('UNDER_REVIEW').first()).toBeVisible();

  // 3. Approver logs in, opens application from Approval Queue, approves, and disburses.
  await logout(page);
  await loginAs(page, 'approver@truedue.test');
  await page.getByRole('link', { name: 'Approval Queue', exact: true }).click();
  await expect(page.getByText('Approver Decision Queue')).toBeVisible();
  await page.getByRole('link', { name: 'View' }).first().click();
  await expect(page).toHaveURL(/\/origination\/applications\/\d+/);
  await page.getByRole('button', { name: 'Approve' }).click();
  await page.getByRole('button', { name: 'Confirm Approve' }).click();
  await expect(page.getByText('APPROVED').first()).toBeVisible();
  await page.getByRole('button', { name: 'Disburse' }).click();
  await expect(page).toHaveURL(/\/loan\/accounts\/\d+/);
  await expect(page.getByText(/12 installments/i)).toBeVisible();

  // 4. Record an EMI repayment in UI and verify receipt summary updates.
  await page.locator('input[formcontrolname="amount"]').fill('5000');
  await page.getByRole('button', { name: 'Submit Repayment' }).click();
  await expect(page.getByText(/Last posted: PAY-/)).toBeVisible();

  // 5. Inspect Portfolio Monitoring dashboard and verify classification bucket canvas renders.
  await page.getByRole('link', { name: 'Portfolio Monitoring', exact: true }).click();
  await expect(page.getByText('Portfolio Monitoring')).toBeVisible();
  await expect(page.getByText('Accounts by Classification Bucket')).toBeVisible();
  const chartCanvas = page.locator('app-bucket-chart canvas');
  await expect(chartCanvas).toBeVisible();
  const box = await chartCanvas.boundingBox();
  expect(box).not.toBeNull();
  expect(box!.width).toBeGreaterThan(0);
  expect(box!.height).toBeGreaterThan(0);
});
