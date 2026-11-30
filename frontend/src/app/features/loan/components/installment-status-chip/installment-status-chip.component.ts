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
      --mat-chip-elevated-container-color: #fff3e0;
    }
    .emi-chip--partial {
      --mat-chip-elevated-container-color: #e3f2fd;
    }
    .emi-chip--paid {
      --mat-chip-elevated-container-color: #e8f5e9;
    }
    .emi-chip--overdue {
      --mat-chip-elevated-container-color: #ffebee;
    }
  `,
})
export class InstallmentStatusChipComponent {
  readonly status = input.required<EmiInstallmentStatus>();

  protected readonly chipClass = computed(
    () => `emi-chip emi-chip--${this.status().toLowerCase()}`
  );
}
