import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatChipsModule } from '@angular/material/chips';
import { LoanStatus } from '../../models/loan-application.model';

@Component({
  selector: 'app-loan-status-chip',
  imports: [MatChipsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-chip-set>
      <mat-chip [class]="chipClass()">{{ status() }}</mat-chip>
    </mat-chip-set>
  `,
  styles: `
    .status-chip--draft {
      --mat-chip-elevated-container-color: #e3f2fd;
    }
    .status-chip--submitted {
      --mat-chip-elevated-container-color: #fff3e0;
    }
    .status-chip--under_review {
      --mat-chip-elevated-container-color: #ede7f6;
    }
    .status-chip--approved {
      --mat-chip-elevated-container-color: #e8f5e9;
    }
    .status-chip--rejected {
      --mat-chip-elevated-container-color: #ffebee;
    }
    .status-chip--disbursed {
      --mat-chip-elevated-container-color: #e0f2f1;
    }
  `,
})
export class LoanStatusChipComponent {
  readonly status = input.required<LoanStatus>();

  protected readonly chipClass = computed(
    () => `status-chip status-chip--${this.status().toLowerCase()}`
  );
}
