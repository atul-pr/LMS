import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { finalize, forkJoin } from 'rxjs';
import { LoanStatusChipComponent } from '../../components/loan-status-chip/loan-status-chip.component';
import { AuditLogEntry } from '../../models/audit-log.model';
import { LoanApplication } from '../../models/loan-application.model';
import { LoanApplicationService } from '../../services/loan-application.service';

@Component({
  selector: 'app-officer-application-detail-page',
  imports: [
    DatePipe,
    DecimalPipe,
    RouterLink,
    MatCardModule,
    MatButtonModule,
    MatProgressSpinnerModule,
    LoanStatusChipComponent,
  ],
  templateUrl: './officer-application-detail.page.html',
  styleUrl: './officer-application-detail.page.scss',
})
export class OfficerApplicationDetailPageComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly applicationService = inject(LoanApplicationService);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly application = signal<LoanApplication | null>(null);
  protected readonly history = signal<AuditLogEntry[]>([]);
  protected readonly loading = signal(true);
  protected readonly startingReview = signal(false);

  ngOnInit(): void {
    const idParam = this.route.snapshot.paramMap.get('id');
    const id = Number(idParam);
    if (!idParam || Number.isNaN(id)) {
      this.loading.set(false);
      return;
    }
    this.loadDetails(id);
  }

  startReview(): void {
    const app = this.application();
    if (!app || app.status !== 'SUBMITTED' || this.startingReview()) {
      return;
    }

    this.startingReview.set(true);
    this.applicationService
      .startReview(app.id)
      .pipe(finalize(() => this.startingReview.set(false)))
      .subscribe((updated) => {
        this.application.set(updated);
        this.snackBar.open(
          `Review started for ${updated.applicationNumber} (KYC: ${updated.kycResult ?? 'N/A'}, Score: ${updated.creditScore ?? 'N/A'}).`,
          'Dismiss',
          { duration: 5000 }
        );
        this.applicationService.getHistory(updated.id).subscribe((entries) => {
          this.history.set(entries);
        });
      });
  }

  private loadDetails(id: number): void {
    this.loading.set(true);
    forkJoin({
      application: this.applicationService.getById(id),
      history: this.applicationService.getHistory(id),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe(({ application, history }) => {
        this.application.set(application);
        this.history.set(history);
      });
  }
}
