import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { finalize, forkJoin } from 'rxjs';
import {
  AccountBalanceRow,
  LedgerEntry,
  TrialBalanceResponse,
} from '../../models/ledger.model';
import { LedgerService } from '../../services/ledger.service';

@Component({
  selector: 'app-general-ledger-page',
  imports: [
    DatePipe,
    DecimalPipe,
    ReactiveFormsModule,
    MatCardModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    MatPaginatorModule,
    MatProgressSpinnerModule,
  ],
  templateUrl: './general-ledger.page.html',
  styleUrl: './general-ledger.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GeneralLedgerPageComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly ledgerService = inject(LedgerService);

  protected readonly trackByAccount = (_index: number, item: AccountBalanceRow): string =>
    item.code;
  protected readonly trackByEntry = (_index: number, item: LedgerEntry): number => item.id;

  protected readonly trialBalance = signal<TrialBalanceResponse | null>(null);
  protected readonly entries = signal<LedgerEntry[]>([]);
  protected readonly totalEntries = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(25);
  protected readonly loading = signal(true);
  protected readonly loadingEntries = signal(false);

  protected readonly accountColumns = [
    'code',
    'name',
    'accountType',
    'debitTotal',
    'creditTotal',
    'netBalance',
    'normalSide',
  ];

  protected readonly entryColumns = [
    'entryTimestamp',
    'transactionRef',
    'accountCode',
    'entryType',
    'amount',
    'loanAccountId',
    'description',
  ];

  protected readonly filterForm = this.fb.nonNullable.group({
    from: [''],
    to: [''],
    accountCode: [''],
    loanAccountId: [''],
    transactionRef: [''],
  });

  ngOnInit(): void {
    this.loadLedgerData(true);
  }

  applyFilters(): void {
    this.pageIndex.set(0);
    this.loadLedgerData(true);
  }

  resetFilters(): void {
    this.filterForm.reset({
      from: '',
      to: '',
      accountCode: '',
      loanAccountId: '',
      transactionRef: '',
    });
    this.pageIndex.set(0);
    this.loadLedgerData(true);
  }

  filterByAccount(code: string): void {
    this.filterForm.patchValue({ accountCode: code });
    this.pageIndex.set(0);
    this.loadEntriesOnly();
  }

  onPageChange(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.loadEntriesOnly();
  }

  private loadLedgerData(refreshTrialBalance: boolean): void {
    const query = this.buildQuery();
    if (!refreshTrialBalance) {
      this.loadEntriesOnly();
      return;
    }

    this.loading.set(true);
    forkJoin({
      trialBalance: this.ledgerService.getTrialBalance(query.from, query.to),
      entriesPage: this.ledgerService.listEntries(query),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ trialBalance, entriesPage }) => {
          this.trialBalance.set(trialBalance);
          this.entries.set(entriesPage.content);
          this.totalEntries.set(entriesPage.totalElements);
        },
        error: () => {
          this.trialBalance.set(null);
          this.entries.set([]);
          this.totalEntries.set(0);
        },
      });
  }

  private loadEntriesOnly(): void {
    this.loadingEntries.set(true);
    this.ledgerService
      .listEntries(this.buildQuery())
      .pipe(finalize(() => this.loadingEntries.set(false)))
      .subscribe((page) => {
        this.entries.set(page.content);
        this.totalEntries.set(page.totalElements);
      });
  }

  private buildQuery() {
    const raw = this.filterForm.getRawValue();
    const parsedLoanId = Number(raw.loanAccountId.trim());
    return {
      from: raw.from.trim() || null,
      to: raw.to.trim() || null,
      accountCode: raw.accountCode.trim() || null,
      loanAccountId:
        raw.loanAccountId.trim() !== '' && Number.isInteger(parsedLoanId) && parsedLoanId > 0
          ? parsedLoanId
          : null,
      transactionRef: raw.transactionRef.trim() || null,
      page: this.pageIndex(),
      size: this.pageSize(),
    };
  }
}
