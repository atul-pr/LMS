import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { AuthService } from '../../../core/auth/auth.service';

@Component({
  selector: 'app-role-home-card',
  imports: [MatCardModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-card appearance="outlined">
      <mat-card-header>
        <mat-card-title>{{ title() }}</mat-card-title>
        <mat-card-subtitle>{{ subtitle() }}</mat-card-subtitle>
      </mat-card-header>
      <mat-card-content>
        <p>Signed in as {{ currentUser()?.fullName ?? 'User' }} ({{ roleLabel() }}).</p>
      </mat-card-content>
    </mat-card>
  `,
})
export class RoleHomeCardComponent {
  private readonly authService = inject(AuthService);

  readonly title = input.required<string>();
  readonly subtitle = input.required<string>();
  readonly roleLabel = input.required<string>();

  protected readonly currentUser = this.authService.currentUser;
}
