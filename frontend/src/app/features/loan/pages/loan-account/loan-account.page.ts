import { ScrollingModule } from '@angular/cdk/scrolling';
import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { finalize, forkJoin, of } from 'rxjs';
import { AuthService } from '../../../../core/auth/auth.service';
import { triggerBlobDownload } from '../../../../shared/utils/file-download.util';
import { InstallmentStatusChipComponent } from '../../components/installment-status-chip/installment-status-chip.component';
import {
  EmiScheduleItem,
  ForeclosureQuote,
  LoanAccount,
  PaymentMethod,
  RepaymentMode,
  RepaymentResponse,
} from '../../models/loan-account.model';
import { LoanService } from '../../services/loan.service';

@Component({
  selector: 'app-loan-account-page',
  imports: [
    DatePipe,
    DecimalPipe,
    ReactiveFormsModule,
    RouterLink,
    ScrollingModule,
    MatCardModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    MatProgressSpinnerModule,
    InstallmentStatusChipComponent,
  ],
  templateUrl: './loan-account.page.html',
  styleUrl: './loan-account.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LoanAccountPageComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly fb = inject(FormBuilder);
  private readonly loanService = inject(LoanService);
  private readonly authService = inject(AuthService);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly trackByInstallment = (_index: number, item: EmiScheduleItem): number =>
    item.id;
  protected readonly trackByRepayment = (_index: number, item: RepaymentResponse): number =>
    item.id;
  protected readonly virtualScrollThreshold = 24;

  protected readonly account = signal<LoanAccount | null>(null);
  protected readonly schedule = signal<EmiScheduleItem[]>([]);
  protected readonly repayments = signal<RepaymentResponse[]>([]);
  protected readonly loading = signal(true);
  protected readonly submittingRepayment = signal(false);
  protected readonly activeIdempotencyKey = signal<string | null>(null);
  protected readonly retryMode = signal(false);
  protected readonly lastRepayment = signal<RepaymentResponse | null>(null);
  protected readonly foreclosureQuote = signal<ForeclosureQuote | null>(null);
  protected readonly loadingQuote = signal(false);
  protected readonly writingOff = signal(false);
  protected readonly downloadingStatement = signal(false);
  protected readonly downloadingReceiptId = signal<number | null>(null);

  protected readonly repaymentColumns = [
    'paidAt',
    'paymentReference',
    'mode',
    'amount',
    'actions',
  ];

  protected readonly displayedColumns = [
    'installmentNumber',
    'dueDate',
    'principalDue',
    'interestDue',
    'totalDue',
    'principalPaid',
    'interestPaid',
    'status',
  ];

  protected readonly paymentMethods: readonly PaymentMethod[] = [
    'UPI',
    'BANK_TRANSFER',
    'ACH',
    'CARD',
    'MANUAL',
  ];

  protected readonly repaymentModes: readonly { value: RepaymentMode; label: string }[] = [
    { value: 'REGULAR', label: 'Regular Repayment' },
    { value: 'PART_PREPAYMENT_REDUCE_EMI', label: 'Part-Prepayment (Reduce EMI)' },
    { value: 'PART_PREPAYMENT_REDUCE_TENURE', label: 'Part-Prepayment (Reduce Tenure)' },
    { value: 'FORECLOSURE', label: 'Full Foreclosure Payoff' },
  ];

  protected readonly repaymentForm = this.fb.nonNullable.group({
    amount: [null as unknown as number, [Validators.required, Validators.min(0.01)]],
    paymentMethod: ['UPI' as PaymentMethod, [Validators.required]],
    mode: ['REGULAR' as RepaymentMode, [Validators.required]],
  });

  protected readonly writeOffForm = this.fb.nonNullable.group({
    reason: ['', [Validators.required, Validators.maxLength(500)]],
  });

  protected readonly totalRemaining = computed(() => {
    const current = this.account();
    if (!current) {
      return 0;
    }
    return Number(
      (
        current.outstandingPrincipal +
        current.outstandingInterest +
        (current.accruedPenalty ?? 0)
      ).toFixed(2)
    );
  });

  protected readonly canRepay = computed(() => {
    const current = this.account();
    return Boolean(current && current.status !== 'CLOSED' && current.status !== 'WRITTEN_OFF');
  });

  protected readonly canWriteOff = computed(() => {
    const current = this.account();
    return Boolean(
      current &&
        current.status === 'DELINQUENT' &&
        current.classification === 'NPA' &&
        this.authService.hasAnyRole?.(['ADMIN'])
    );
  });

  protected readonly backRoute = computed(() => this.authService.homeRouteForCurrentUser());

  private lastPayloadSignature: string | null = null;

  ngOnInit(): void {
    this.repaymentForm.valueChanges.subscribe(() => {
      if (!this.submittingRepayment()) {
        const signature = this.buildPayloadSignature();
        if (signature !== this.lastPayloadSignature) {
          this.activeIdempotencyKey.set(null);
          this.retryMode.set(false);
          this.lastPayloadSignature = null;
        }
      }
    });

    const idParam = this.route.snapshot.paramMap.get('id');
    const accountId = Number(idParam);
    if (!idParam || Number.isNaN(accountId)) {
      this.loading.set(false);
      return;
    }
    this.loadAccountData(accountId);
  }

  submitRepayment(): void {
    const current = this.account();
    if (!current || !this.canRepay() || this.submittingRepayment()) {
      return;
    }

    if (this.repaymentForm.invalid) {
      this.repaymentForm.markAllAsTouched();
      return;
    }

    const { amount, paymentMethod, mode } = this.repaymentForm.getRawValue();
    const numericAmount = Number(amount);
    if (!Number.isFinite(numericAmount) || numericAmount <= 0) {
      this.repaymentForm.controls.amount.setErrors({ min: true });
      return;
    }

    const payloadSignature = this.buildPayloadSignature();
    let idempotencyKey = this.activeIdempotencyKey();
    if (!idempotencyKey || payloadSignature !== this.lastPayloadSignature) {
      idempotencyKey = this.loanService.createIdempotencyKey();
      this.activeIdempotencyKey.set(idempotencyKey);
      this.lastPayloadSignature = payloadSignature;
    }

    this.submittingRepayment.set(true);
    this.loanService
      .postRepayment(
        current.id,
        { amount: Number(numericAmount.toFixed(2)), paymentMethod, mode },
        idempotencyKey
      )
      .pipe(finalize(() => this.submittingRepayment.set(false)))
      .subscribe({
        next: (response) => {
          this.lastRepayment.set(response);
          this.foreclosureQuote.set(null);
          this.activeIdempotencyKey.set(null);
          this.lastPayloadSignature = null;
          this.retryMode.set(false);
          this.repaymentForm.reset({
            amount: null as unknown as number,
            paymentMethod,
            mode: 'REGULAR',
          });
          this.snackBar.open(
            `Repayment ${response.paymentReference} posted (${response.amount.toFixed(2)}).`,
            'Dismiss',
            { duration: 4500 }
          );
          this.loadAccountData(current.id);
        },
        error: () => {
          // Retain the generated Idempotency-Key so retrying the same submission stays idempotent.
          this.retryMode.set(true);
        },
      });
  }

  onRepaymentModeChange(mode: RepaymentMode): void {
    if (mode === 'FORECLOSURE') {
      this.fetchForeclosureQuote(true);
    }
  }

  fetchForeclosureQuote(prefillAmount = false): void {
    const current = this.account();
    if (!current || !this.canRepay() || this.loadingQuote()) {
      return;
    }
    this.loadingQuote.set(true);
    this.loanService
      .getForeclosureQuote(current.id)
      .pipe(finalize(() => this.loadingQuote.set(false)))
      .subscribe((quote) => {
        this.foreclosureQuote.set(quote);
        if (prefillAmount) {
          this.repaymentForm.patchValue({
            mode: 'FORECLOSURE',
            amount: quote.totalPayoffAmount,
          });
        }
      });
  }

  submitWriteOff(): void {
    const current = this.account();
    if (!current || !this.canWriteOff() || this.writingOff()) {
      return;
    }
    if (this.writeOffForm.invalid) {
      this.writeOffForm.markAllAsTouched();
      return;
    }

    const reason = this.writeOffForm.getRawValue().reason.trim();
    this.writingOff.set(true);
    this.loanService
      .writeOffAccount(current.id, reason)
      .pipe(finalize(() => this.writingOff.set(false)))
      .subscribe((updated) => {
        this.account.set(updated);
        this.writeOffForm.reset({ reason: '' });
        this.snackBar.open(`Account ${updated.accountNumber} written off.`, 'Dismiss', {
          duration: 4500,
        });
      });
  }

  downloadStatement(): void {
    const current = this.account();
    if (!current || this.downloadingStatement()) {
      return;
    }
    this.downloadingStatement.set(true);
    this.loanService
      .downloadStatement(current.id)
      .pipe(finalize(() => this.downloadingStatement.set(false)))
      .subscribe((blob) => {
        triggerBlobDownload(blob, `statement-${current.accountNumber}.pdf`);
      });
  }

  downloadRepaymentReceipt(repayment: RepaymentResponse): void {
    const current = this.account();
    if (!current || this.downloadingReceiptId() === repayment.id) {
      return;
    }
    this.downloadingReceiptId.set(repayment.id);
    this.loanService
      .downloadRepaymentReceipt(current.id, repayment.id)
      .pipe(finalize(() => this.downloadingReceiptId.set(null)))
      .subscribe((blob) => {
        triggerBlobDownload(blob, `repayment-receipt-${repayment.paymentReference}.pdf`);
      });
  }

  private buildPayloadSignature(): string {
    const { amount, paymentMethod, mode } = this.repaymentForm.getRawValue();
    const numericAmount = Number(amount);
    const amountKey = Number.isFinite(numericAmount) ? numericAmount.toFixed(2) : '';
    return `${mode}:${paymentMethod}:${amountKey}`;
  }

  private loadAccountData(accountId: number): void {
    this.loading.set(true);
    const repayments$ = this.loanService.listRepayments
      ? this.loanService.listRepayments(accountId)
      : of([] as RepaymentResponse[]);
    forkJoin({
      account: this.loanService.getAccount(accountId),
      schedule: this.loanService.getSchedule(accountId),
      repayments: repayments$,
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ account, schedule, repayments }) => {
          this.account.set(account);
          this.schedule.set(schedule);
          this.repayments.set(repayments);
        },
        error: () => {
          this.account.set(null);
          this.schedule.set([]);
          this.repayments.set([]);
        },
      });
  }
}
