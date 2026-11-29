import { Component } from '@angular/core';
import { RoleHomeCardComponent } from '../../../../shared/components/role-home-card/role-home-card.component';

@Component({
  selector: 'app-approver-home-page',
  imports: [RoleHomeCardComponent],
  template: `
    <app-role-home-card
      title="Credit Approver Desk"
      subtitle="Evaluate reviewed applications and record approval decisions"
      roleLabel="APPROVER"
    />
  `,
})
export class ApproverHomePageComponent {}
