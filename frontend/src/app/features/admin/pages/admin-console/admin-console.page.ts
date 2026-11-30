import { DatePipe, DecimalPipe, JsonPipe, KeyValuePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { finalize, forkJoin } from 'rxjs';
import { LoanProduct, LoanProductStatus } from '../../../origination/models/loan-product.model';
import { LoanProductService } from '../../../origination/services/loan-product.service';
import {
  ActuatorHealthResponse,
  ActuatorMetricDetail,
  OutboxEvent,
} from '../../models/admin.model';
import { AdminService } from '../../services/admin.service';

@Component({
  selector: 'app-admin-console-page',
  imports: [
    DatePipe,
    DecimalPipe,
    JsonPipe,
    KeyValuePipe,
    ReactiveFormsModule,
    MatTabsModule,
    MatCardModule,
    MatTableModule,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatProgressSpinnerModule,
  ],
  templateUrl: './admin-console.page.html',
  styleUrl: './admin-console.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdminConsolePageComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly loanProductService = inject(LoanProductService);
  private readonly adminService = inject(AdminService);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly trackByProduct = (_index: number, item: LoanProduct): number => item.id;
  protected readonly trackByOutbox = (_index: number, item: OutboxEvent): number => item.id;

  protected readonly productColumns = [
    'code',
    'name',
    'amountRange',
    'tenureRange',
    'interestRate',
    'processingFeeRate',
    'status',
    'actions',
  ];
  protected readonly outboxColumns = [
    'id',
    'eventType',
    'aggregateId',
    'retryCount',
    'processedAt',
    'actions',
  ];

  protected readonly products = signal<LoanProduct[]>([]);
  protected readonly failedOutbox = signal<OutboxEvent[]>([]);
  protected readonly health = signal<ActuatorHealthResponse | null>(null);
  protected readonly metricNames = signal<string[]>([]);
  protected readonly selectedMetricName = signal<string | null>(null);
  protected readonly selectedMetricDetail = signal<ActuatorMetricDetail | null>(null);

  protected readonly loading = signal(true);
  protected readonly submittingProduct = signal(false);
  protected readonly updatingProductId = signal<number | null>(null);
  protected readonly retryingOutboxId = signal<number | null>(null);
  protected readonly loadingMetric = signal(false);

  protected readonly productForm = this.fb.nonNullable.group({
    code: ['', [Validators.required, Validators.maxLength(50), Validators.pattern(/^[A-Za-z0-9_-]{2,50}$/)]],
    name: ['', [Validators.required, Validators.maxLength(150)]],
    minAmount: [10000, [Validators.required, Validators.min(1)]],
    maxAmount: [500000, [Validators.required, Validators.min(1)]],
    interestRate: [12.5, [Validators.required, Validators.min(0)]],
    processingFeeRate: [1.0, [Validators.required, Validators.min(0)]],
    minTenureMonths: [6, [Validators.required, Validators.min(1)]],
    maxTenureMonths: [60, [Validators.required, Validators.min(1)]],
  });

  ngOnInit(): void {
    this.loadConsoleData();
  }

  loadConsoleData(): void {
    this.loading.set(true);
    forkJoin({
      products: this.loanProductService.listAllProducts(),
      failedOutbox: this.adminService.listFailedOutbox(50),
      health: this.adminService.getHealth(),
      metrics: this.adminService.listMetricNames(),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe(({ products, failedOutbox, health, metrics }) => {
        this.products.set(products);
        this.failedOutbox.set(failedOutbox);
        this.health.set(health);
        this.metricNames.set(metrics.names);
        if (metrics.names.length > 0 && !this.selectedMetricName()) {
          const preferred = metrics.names.includes('jvm.memory.used')
            ? 'jvm.memory.used'
            : metrics.names[0];
          this.onMetricChange(preferred);
        }
      });
  }

  createProduct(): void {
    if (this.productForm.invalid || this.submittingProduct()) {
      this.productForm.markAllAsTouched();
      return;
    }

    const raw = this.productForm.getRawValue();
    this.submittingProduct.set(true);
    this.loanProductService
      .createProduct({
        code: raw.code.trim().toUpperCase(),
        name: raw.name.trim(),
        minAmount: Number(raw.minAmount),
        maxAmount: Number(raw.maxAmount),
        interestRate: Number(raw.interestRate),
        processingFeeRate: Number(raw.processingFeeRate),
        minTenureMonths: Number(raw.minTenureMonths),
        maxTenureMonths: Number(raw.maxTenureMonths),
      })
      .pipe(finalize(() => this.submittingProduct.set(false)))
      .subscribe((created) => {
        this.products.update((existing) => [...existing, created]);
        this.productForm.reset({
          code: '',
          name: '',
          minAmount: 10000,
          maxAmount: 500000,
          interestRate: 12.5,
          processingFeeRate: 1.0,
          minTenureMonths: 6,
          maxTenureMonths: 60,
        });
        this.snackBar.open(`Loan product ${created.code} created.`, 'Dismiss', { duration: 4000 });
      });
  }

  toggleProductStatus(product: LoanProduct): void {
    if (this.updatingProductId() === product.id) {
      return;
    }

    const nextStatus: LoanProductStatus = product.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    this.updatingProductId.set(product.id);
    this.loanProductService
      .updateProductRates(product.id, {
        interestRate: product.interestRate,
        processingFeeRate: product.processingFeeRate,
        status: nextStatus,
      })
      .pipe(finalize(() => this.updatingProductId.set(null)))
      .subscribe((updated) => {
        this.products.update((items) =>
          items.map((item) => (item.id === updated.id ? updated : item))
        );
        this.snackBar.open(
          `Product ${updated.code} is now ${updated.status}.`,
          'Dismiss',
          { duration: 3500 }
        );
      });
  }

  retryOutbox(event: OutboxEvent): void {
    if (this.retryingOutboxId() === event.id) {
      return;
    }
    this.retryingOutboxId.set(event.id);
    this.adminService
      .retryOutboxEvent(event.id)
      .pipe(finalize(() => this.retryingOutboxId.set(null)))
      .subscribe(() => {
        this.failedOutbox.update((items) => items.filter((item) => item.id !== event.id));
        this.snackBar.open(`Outbox event #${event.id} requeued.`, 'Dismiss', { duration: 3500 });
      });
  }

  onMetricChange(metricName: string): void {
    this.selectedMetricName.set(metricName);
    this.loadingMetric.set(true);
    this.adminService
      .getMetric(metricName)
      .pipe(finalize(() => this.loadingMetric.set(false)))
      .subscribe((detail) => this.selectedMetricDetail.set(detail));
  }
}
