import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';

interface QuickWorkspaceLink {
  title: string;
  description: string;
  route: string;
  icon: string;
}

const WORKSPACE_SHORTCUTS: Record<string, readonly QuickWorkspaceLink[]> = {
  CUSTOMER: [
    {
      title: 'Customer Profile & KYC',
      description: 'Verify borrower identity, national ID, and income details.',
      route: '/customer/profile',
      icon: 'badge',
    },
    {
      title: 'Apply for Loan',
      description: 'Configure product terms and submit a new loan request.',
      route: '/origination/apply',
      icon: 'post_add',
    },
    {
      title: 'My Applications',
      description: 'Track review milestones, sanction letters, and audit logs.',
      route: '/origination/applications',
      icon: 'list_alt',
    },
    {
      title: 'Loan Accounts',
      description: 'View EMI schedules, statements, and post repayments.',
      route: '/loan/accounts',
      icon: 'account_balance_wallet',
    },
  ],
  LOAN_OFFICER: [
    {
      title: 'Officer Review Queue',
      description: 'Pick up submitted applications and trigger KYC & credit checks.',
      route: '/origination/officer/queue',
      icon: 'rate_review',
    },
    {
      title: 'Loan Accounts',
      description: 'Disburse approved loans and inspect servicing accounts.',
      route: '/loan/accounts',
      icon: 'account_balance_wallet',
    },
    {
      title: 'Portfolio Monitoring',
      description: 'Monitor SMA buckets, DPD trends, and risky accounts.',
      route: '/monitoring',
      icon: 'monitoring',
    },
  ],
  APPROVER: [
    {
      title: 'Approval Decision Queue',
      description: 'Evaluate KYC and bureau scores to approve or reject loans.',
      route: '/origination/approver/queue',
      icon: 'fact_check',
    },
    {
      title: 'General Ledger & Trial Balance',
      description: 'Verify DEBIT/CREDIT parity and inspect partitioned entries.',
      route: '/ledger',
      icon: 'account_balance',
    },
    {
      title: 'Portfolio Monitoring',
      description: 'Inspect portfolio health and NPA concentrations.',
      route: '/monitoring',
      icon: 'monitoring',
    },
  ],
  ADMIN: [
    {
      title: 'Admin Console',
      description: 'Manage products, dead-letter outbox retries, and health.',
      route: '/admin',
      icon: 'tune',
    },
    {
      title: 'General Ledger & Trial Balance',
      description: 'Audit account balances and date-filtered postings.',
      route: '/ledger',
      icon: 'account_balance',
    },
    {
      title: 'Portfolio Monitoring',
      description: 'Track portfolio delinquency buckets and risky accounts.',
      route: '/monitoring',
      icon: 'monitoring',
    },
    {
      title: 'Loan Accounts',
      description: 'Manage active accounts and NPA write-off workflows.',
      route: '/loan/accounts',
      icon: 'account_balance_wallet',
    },
  ],
};

@Component({
  selector: 'app-role-home-card',
  imports: [MatCardModule, MatButtonModule, MatIconModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="crm-page home-workspace">
      <mat-card appearance="outlined" class="home-banner">
        <div class="home-banner__content">
          <div>
            <span class="crm-pill crm-pill--info">{{ roleLabel() }}</span>
            <h1>{{ title() }}</h1>
            <p class="crm-page-subtitle">{{ subtitle() }}</p>
          </div>
          <div class="home-banner__user">
            <span class="crm-kv-label">Signed in operator</span>
            <strong>{{ currentUser()?.fullName ?? 'User' }}</strong>
          </div>
        </div>
      </mat-card>

      <div class="shortcut-grid">
        @for (card of shortcuts(); track card.route) {
          <a [routerLink]="card.route" class="shortcut-card">
            <div class="shortcut-card__icon">
              <mat-icon>{{ card.icon }}</mat-icon>
            </div>
            <div class="shortcut-card__body">
              <strong>{{ card.title }}</strong>
              <span>{{ card.description }}</span>
            </div>
          </a>
        }
      </div>
    </section>
  `,
  styles: `
    .home-banner {
      padding: 20px 22px;
      background: linear-gradient(135deg, #ffffff 0%, #f8fafc 100%);
    }

    .home-banner__content {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: center;
      gap: 16px;

      h1 {
        margin: 8px 0 4px;
        font-size: 1.5rem;
        font-weight: 700;
        letter-spacing: -0.02em;
      }
    }

    .home-banner__user {
      display: flex;
      flex-direction: column;
      gap: 2px;
      text-align: right;
    }

    .shortcut-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(250px, 1fr));
      gap: 14px;
    }

    .shortcut-card {
      display: flex;
      align-items: flex-start;
      gap: 14px;
      padding: 18px;
      border-radius: var(--crm-radius-lg);
      border: 1px solid var(--crm-border);
      background: var(--crm-surface);
      box-shadow: var(--crm-shadow-xs);
      text-decoration: none;
      color: inherit;
      transition: border-color 140ms ease, box-shadow 140ms ease, transform 140ms ease;
    }

    .shortcut-card:hover {
      border-color: #93c5fd;
      box-shadow: var(--crm-shadow-sm);
      transform: translateY(-1px);
    }

    .shortcut-card__icon {
      width: 40px;
      height: 40px;
      border-radius: 10px;
      background: var(--crm-accent-soft);
      color: var(--crm-accent-strong);
      display: inline-flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
    }

    .shortcut-card__body {
      display: flex;
      flex-direction: column;
      gap: 4px;

      strong {
        font-size: 0.95rem;
        font-weight: 600;
        color: var(--crm-text-primary);
      }

      span {
        font-size: 0.83rem;
        color: var(--crm-text-muted);
        line-height: 1.45;
      }
    }
  `,
})
export class RoleHomeCardComponent {
  private readonly authService = inject(AuthService);

  readonly title = input.required<string>();
  readonly subtitle = input.required<string>();
  readonly roleLabel = input.required<string>();

  protected readonly currentUser = this.authService.currentUser;
  protected readonly shortcuts = computed(() => WORKSPACE_SHORTCUTS[this.roleLabel()] ?? []);
}
