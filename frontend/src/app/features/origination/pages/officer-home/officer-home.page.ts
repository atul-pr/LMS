import { Component } from '@angular/core';
import { RoleHomeCardComponent } from '../../../../shared/components/role-home-card/role-home-card.component';

@Component({
  selector: 'app-officer-home-page',
  imports: [RoleHomeCardComponent],
  template: `
    <app-role-home-card
      title="Loan Officer Workspace"
      subtitle="Review submitted loan applications and run verification checks"
      roleLabel="LOAN_OFFICER"
    />
  `,
})
export class LoanOfficerHomePageComponent {}
