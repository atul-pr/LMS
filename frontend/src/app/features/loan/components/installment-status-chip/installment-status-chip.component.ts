import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatChipsModule } from '@angular/material/chips';
import { EmiInstallmentStatus } from '../../models/loan-account.model';

@Component({
  selector: 'app-installment-status-chip',
  imports: [MatChipsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-chip-set>
      <mat-chip [class]="chipClass()">{{ status() }}</mat-chip>
    </mat-chip-set>
  `,
  styles: `
    .emi-chip--pending {
      --mat-chip-elevated-container-color: #fef3c7;
      --mat-chip-label-text-color: #92400e;
    }
    .emi-chip--partial {
      --mat-chip-elevated-container-color: #e0f2fe;
      --mat-chip-label-text-color: #075985;
    }
    .emi-chip--paid {
      --mat-chip-elevated-container-color: #dcfce7;
      --mat-chip-label-text-color: #166534;
    }
    .emi-chip--overdue {
      --mat-chip-elevated-container-color: #fee2e2;
      --mat-chip-label-text-color: #991b1b;
    }
  `,
})
export class InstallmentStatusChipComponent {
  readonly status = input.required<EmiInstallmentStatus>();

  protected readonly chipClass = computed(
    () => `emi-chip emi-chip--${this.status().toLowerCase()}`
  );
}
