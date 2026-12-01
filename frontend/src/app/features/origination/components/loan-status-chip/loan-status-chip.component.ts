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
      --mat-chip-elevated-container-color: #e0f2fe;
      --mat-chip-label-text-color: #075985;
    }
    .status-chip--submitted {
      --mat-chip-elevated-container-color: #fef3c7;
      --mat-chip-label-text-color: #92400e;
    }
    .status-chip--under_review {
      --mat-chip-elevated-container-color: #ede9fe;
      --mat-chip-label-text-color: #5b21b6;
    }
    .status-chip--approved {
      --mat-chip-elevated-container-color: #dcfce7;
      --mat-chip-label-text-color: #166534;
    }
    .status-chip--rejected {
      --mat-chip-elevated-container-color: #fee2e2;
      --mat-chip-label-text-color: #991b1b;
    }
    .status-chip--disbursed {
      --mat-chip-elevated-container-color: #ccfbf1;
      --mat-chip-label-text-color: #115e59;
    }
    .status-chip--cancelled {
      --mat-chip-elevated-container-color: #e2e8f0;
      --mat-chip-label-text-color: #475569;
    }
  `,
})
export class LoanStatusChipComponent {
  readonly status = input.required<LoanStatus>();

  protected readonly chipClass = computed(
    () => `status-chip status-chip--${this.status().toLowerCase()}`
  );
}
