import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatListModule } from '@angular/material/list';
import { MatSidenavModule } from '@angular/material/sidenav';
import { MatToolbarModule } from '@angular/material/toolbar';
import {
  NavigationEnd,
  Router,
  RouterLink,
  RouterLinkActive,
  RouterOutlet,
} from '@angular/router';
import { filter } from 'rxjs';
import { RoleName } from '../../core/auth/auth.models';
import { AuthService } from '../../core/auth/auth.service';

interface NavItem {
  label: string;
  route: string;
  icon: string;
  group: 'Workspace' | 'Origination' | 'Servicing & Risk' | 'Administration';
  roles: readonly RoleName[];
}

interface NavSection {
  title: NavItem['group'];
  items: readonly NavItem[];
}

const NAV_ITEMS: readonly NavItem[] = [
  { label: 'Customer Home', route: '/home/customer', icon: 'dashboard', group: 'Workspace', roles: ['CUSTOMER'] },
  { label: 'Loan Officer Home', route: '/home/officer', icon: 'assignment', group: 'Workspace', roles: ['LOAN_OFFICER'] },
  { label: 'Approver Home', route: '/home/approver', icon: 'verified', group: 'Workspace', roles: ['APPROVER'] },
  { label: 'Admin Home', route: '/home/admin', icon: 'admin_panel_settings', group: 'Workspace', roles: ['ADMIN'] },

  { label: 'Customer Profile', route: '/customer/profile', icon: 'badge', group: 'Origination', roles: ['CUSTOMER'] },
  { label: 'Apply for Loan', route: '/origination/apply', icon: 'post_add', group: 'Origination', roles: ['CUSTOMER'] },
  { label: 'My Applications', route: '/origination/applications', icon: 'list_alt', group: 'Origination', roles: ['CUSTOMER'] },
  { label: 'Review Queue', route: '/origination/officer/queue', icon: 'rate_review', group: 'Origination', roles: ['LOAN_OFFICER'] },
  { label: 'Approval Queue', route: '/origination/approver/queue', icon: 'fact_check', group: 'Origination', roles: ['APPROVER'] },

  {
    label: 'Customers Directory',
    route: '/customer/directory',
    icon: 'people',
    group: 'Servicing & Risk',
    roles: ['LOAN_OFFICER', 'APPROVER', 'ADMIN'],
  },
  {
    label: 'Loan Accounts',
    route: '/loan/accounts',
    icon: 'account_balance_wallet',
    group: 'Servicing & Risk',
    roles: ['CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN'],
  },
  {
    label: 'Portfolio Monitoring',
    route: '/monitoring',
    icon: 'monitoring',
    group: 'Servicing & Risk',
    roles: ['LOAN_OFFICER', 'APPROVER', 'ADMIN'],
  },
  {
    label: 'General Ledger',
    route: '/ledger',
    icon: 'account_balance',
    group: 'Servicing & Risk',
    roles: ['APPROVER', 'ADMIN'],
  },
  { label: 'Admin Console', route: '/admin', icon: 'tune', group: 'Administration', roles: ['ADMIN'] },
];

const GROUP_ORDER: readonly NavItem['group'][] = [
  'Workspace',
  'Origination',
  'Servicing & Risk',
  'Administration',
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
  private readonly router = inject(Router);

  protected readonly currentUser = this.authService.currentUser;
  protected readonly currentUrl = signal(this.router.url);

  protected readonly visibleNavItems = computed(() => {
    const user = this.currentUser();
    if (!user) {
      return [];
    }
    return NAV_ITEMS.filter((item) => item.roles.some((role) => user.roles.includes(role)));
  });

  protected readonly visibleNavSections = computed<readonly NavSection[]>(() => {
    const visible = this.visibleNavItems();
    return GROUP_ORDER.map((group) => ({
      title: group,
      items: visible.filter((item) => item.group === group),
    })).filter((section) => section.items.length > 0);
  });

  protected readonly primaryRoleLabel = computed(() => {
    const roles = this.currentUser()?.roles ?? [];
    return roles[0] ?? 'USER';
  });

  protected readonly userInitials = computed(() => {
    const name = this.currentUser()?.fullName?.trim();
    if (!name) {
      return 'TD';
    }
    const parts = name.split(/\s+/).filter(Boolean);
    if (parts.length === 1) {
      return parts[0].slice(0, 2).toUpperCase();
    }
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  });

  protected readonly pageSectionTitle = computed(() => {
    const url = this.currentUrl();
    const matched = this.visibleNavItems().find((item) => url.startsWith(item.route));
    if (matched) {
      return matched.label;
    }
    if (url.includes('/origination/applications/')) {
      return 'Application Record';
    }
    if (url.includes('/loan/accounts/')) {
      return 'Loan Servicing Account';
    }
    if (url.match(/^\/customer\/\d+/)) {
      return 'Borrower 360 Profile';
    }
    return 'CRM Workspace';
  });

  constructor() {
    this.router.events
      .pipe(
        filter((event): event is NavigationEnd => event instanceof NavigationEnd),
        takeUntilDestroyed()
      )
      .subscribe((event) => {
        this.currentUrl.set(event.urlAfterRedirects);
      });
  }

  onQuickJump(rawQuery: string, input: HTMLInputElement): void {
    const query = rawQuery.trim().toLowerCase();
    if (!query) {
      return;
    }

    const loanMatch = query.match(/^(?:ln[:#\s-]*)(\d+)$/);
    if (loanMatch) {
      input.value = '';
      void this.router.navigate(['/loan/accounts', Number(loanMatch[1])]);
      return;
    }

    const appMatch = query.match(/^(?:app[:#\s-]*)?(\d+)$/);
    if (appMatch) {
      input.value = '';
      void this.router.navigate(['/origination/applications', Number(appMatch[1])]);
      return;
    }

    const navMatch = this.visibleNavItems().find((item) =>
      item.label.toLowerCase().includes(query)
    );
    if (navMatch) {
      input.value = '';
      void this.router.navigateByUrl(navMatch.route);
    }
  }

  logout(): void {
    this.authService.logout().subscribe();
  }
}
