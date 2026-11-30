import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatListModule } from '@angular/material/list';
import { MatSidenavModule } from '@angular/material/sidenav';
import { MatToolbarModule } from '@angular/material/toolbar';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { RoleName } from '../../core/auth/auth.models';
import { AuthService } from '../../core/auth/auth.service';

interface NavItem {
  label: string;
  route: string;
  icon: string;
  roles: readonly RoleName[];
}

const NAV_ITEMS: readonly NavItem[] = [
  { label: 'Customer Home', route: '/home/customer', icon: 'person', roles: ['CUSTOMER'] },
  { label: 'Customer Profile', route: '/customer/profile', icon: 'badge', roles: ['CUSTOMER'] },
  { label: 'Apply for Loan', route: '/origination/apply', icon: 'post_add', roles: ['CUSTOMER'] },
  { label: 'My Applications', route: '/origination/applications', icon: 'list_alt', roles: ['CUSTOMER'] },
  { label: 'Loan Officer Home', route: '/home/officer', icon: 'assignment', roles: ['LOAN_OFFICER'] },
  { label: 'Review Queue', route: '/origination/officer/queue', icon: 'rate_review', roles: ['LOAN_OFFICER'] },
  { label: 'Approver Home', route: '/home/approver', icon: 'verified', roles: ['APPROVER'] },
  { label: 'Approval Queue', route: '/origination/approver/queue', icon: 'fact_check', roles: ['APPROVER'] },
  {
    label: 'Loan Accounts',
    route: '/loan/accounts',
    icon: 'account_balance_wallet',
    roles: ['CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN'],
  },
  { label: 'Portfolio Monitoring', route: '/monitoring', icon: 'monitoring', roles: ['LOAN_OFFICER', 'APPROVER', 'ADMIN'] },
  { label: 'General Ledger', route: '/ledger', icon: 'account_balance', roles: ['APPROVER', 'ADMIN'] },
  { label: 'Admin Home', route: '/home/admin', icon: 'admin_panel_settings', roles: ['ADMIN'] },
  { label: 'Admin Console', route: '/admin', icon: 'tune', roles: ['ADMIN'] },
];

@Component({
  selector: 'app-main-layout',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatToolbarModule,
    MatSidenavModule,
    MatListModule,
    MatIconModule,
    MatButtonModule,
  ],
  templateUrl: './main-layout.component.html',
  styleUrl: './main-layout.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MainLayoutComponent {
  private readonly authService = inject(AuthService);

  protected readonly currentUser = this.authService.currentUser;

  protected readonly visibleNavItems = computed(() => {
    const user = this.currentUser();
    if (!user) {
      return [];
    }
    return NAV_ITEMS.filter((item) => item.roles.some((role) => user.roles.includes(role)));
  });

  logout(): void {
    this.authService.logout().subscribe();
  }
}
