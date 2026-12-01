import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { CustomerProfile, KycStatus } from '../../models/customer.model';
import { CustomerService } from '../../services/customer.service';

@Component({
  selector: 'app-customers-directory-page',
  imports: [
    DatePipe,
    DecimalPipe,
    ReactiveFormsModule,
    RouterLink,
    MatCardModule,
    MatTableModule,
    MatPaginatorModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatProgressSpinnerModule,
  ],
  templateUrl: './customers-directory.page.html',
  styleUrl: './customers-directory.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CustomersDirectoryPageComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly customerService = inject(CustomerService);

  protected readonly trackByCustomer = (_index: number, item: CustomerProfile): number => item.id;
  protected readonly displayedColumns = [
    'customer',
    'phone',
    'kycStatus',
    'creditScore',
    'monthlyIncome',
    'createdAt',
    'actions',
  ];
  protected readonly kycStatuses: readonly KycStatus[] = ['PENDING', 'VERIFIED', 'REJECTED'];

  protected readonly customers = signal<CustomerProfile[]>([]);
  protected readonly totalElements = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(20);
  protected readonly loading = signal(false);

  protected readonly filterForm = this.fb.nonNullable.group({
    q: [''],
    kycStatus: ['' as KycStatus | ''],
  });

  protected readonly verifiedPageCount = computed(
    () => this.customers().filter((c) => c.kycStatus === 'VERIFIED').length
  );
  protected readonly pendingPageCount = computed(
    () => this.customers().filter((c) => c.kycStatus === 'PENDING').length
  );
  protected readonly avgMonthlyIncome = computed(() => {
    const items = this.customers();
    if (items.length === 0) {
      return 0;
    }
    const sum = items.reduce((acc, item) => acc + item.monthlyIncome, 0);
    return sum / items.length;
  });

  ngOnInit(): void {
    this.loadCustomers();
  }

  applyFilters(): void {
    this.pageIndex.set(0);
    this.loadCustomers();
  }

  resetFilters(): void {
    this.filterForm.reset({ q: '', kycStatus: '' });
    this.pageIndex.set(0);
    this.loadCustomers();
  }

  onPageChange(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.loadCustomers();
  }

  loadCustomers(): void {
    const raw = this.filterForm.getRawValue();
    this.loading.set(true);
    this.customerService
      .listCustomers({
        q: raw.q,
        kycStatus: raw.kycStatus,
        page: this.pageIndex(),
        size: this.pageSize(),
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe((page) => {
        this.customers.set(page.content);
        this.totalElements.set(page.totalElements);
      });
  }

  protected kycPillClass(status: KycStatus): string {
    switch (status) {
      case 'VERIFIED':
        return 'crm-pill crm-pill--success';
      case 'PENDING':
        return 'crm-pill crm-pill--warn';
      case 'REJECTED':
        return 'crm-pill crm-pill--danger';
      default:
        return 'crm-pill crm-pill--neutral';
    }
  }
}
