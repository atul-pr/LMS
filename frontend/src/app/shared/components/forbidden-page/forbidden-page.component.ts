import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';

@Component({
  selector: 'app-forbidden-page',
  imports: [MatCardModule, MatButtonModule, RouterLink],
  template: `
    <section style="min-height: 100vh; display: flex; align-items: center; justify-content: center; padding: 24px;">
      <mat-card appearance="outlined" style="max-width: 440px; width: 100%;">
        <mat-card-header>
          <mat-card-title>403 — Access Denied</mat-card-title>
          <mat-card-subtitle>You do not have permission to view this page.</mat-card-subtitle>
        </mat-card-header>
        <mat-card-actions>
          <a mat-flat-button color="primary" [routerLink]="backRoute()">Return Home</a>
        </mat-card-actions>
      </mat-card>
    </section>
  `,
})
export class ForbiddenPageComponent {
  private readonly authService = inject(AuthService);

  protected backRoute(): string {
    return this.authService.homeRouteForCurrentUser();
  }
}
