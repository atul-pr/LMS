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
import { finalize, forkJoin } from 'rxjs';
import { AuthService } from '../../../../core/auth/auth.service';
import { InstallmentStatusChipComponent } from '../../components/installment-status-chip/installment-status-chip.component';
import {
  EmiScheduleItem,
  LoanAccount,
  PaymentMethod,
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
  protected readonly virtualScrollThreshold = 24;

  protected readonly account = signal<LoanAccount | null>(null);
  protected readonly schedule = signal<EmiScheduleItem[]>([]);
  protected readonly loading = signal(true);
  protected readonly submittingRepayment = signal(false);
  protected readonly activeIdempotencyKey = signal<string | null>(null);
  protected readonly retryMode = signal(false);
  protected readonly lastRepayment = signal<RepaymentResponse | null>(null);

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

  protected readonly repaymentForm = this.fb.nonNullable.group({
    amount: [null as unknown as number, [Validators.required, Validators.min(0.01)]],
    paymentMethod: ['UPI' as PaymentMethod, [Validators.required]],
  });

  protected readonly totalRemaining = computed(() => {
    const current = this.account();
    if (!current) {
      return 0;
    }
    return Number((current.outstandingPrincipal + current.outstandingInterest).toFixed(2));
  });

  protected readonly canRepay = computed(() => {
    const current = this.account();
    return Boolean(current && current.status !== 'CLOSED' && current.status !== 'WRITTEN_OFF');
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

    const { amount, paymentMethod } = this.repaymentForm.getRawValue();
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
        { amount: Number(numericAmount.toFixed(2)), paymentMethod },
        idempotencyKey
      )
      .pipe(finalize(() => this.submittingRepayment.set(false)))
      .subscribe({
        next: (response) => {
          this.lastRepayment.set(response);
          this.activeIdempotencyKey.set(null);
          this.lastPayloadSignature = null;
          this.retryMode.set(false);
          this.repaymentForm.reset({ amount: null as unknown as number, paymentMethod });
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

  private buildPayloadSignature(): string {
    const { amount, paymentMethod } = this.repaymentForm.getRawValue();
    const numericAmount = Number(amount);
    const amountKey = Number.isFinite(numericAmount) ? numericAmount.toFixed(2) : '';
    return `${paymentMethod}:${amountKey}`;
  }

  private loadAccountData(accountId: number): void {
    this.loading.set(true);
    forkJoin({
      account: this.loanService.getAccount(accountId),
      schedule: this.loanService.getSchedule(accountId),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ account, schedule }) => {
          this.account.set(account);
          this.schedule.set(schedule);
        },
        error: () => {
          this.account.set(null);
          this.schedule.set([]);
        },
      });
  }
}
