import { Component } from '@angular/core';
import { RoleHomeCardComponent } from '../../../../shared/components/role-home-card/role-home-card.component';

@Component({
  selector: 'app-customer-home-page',
  imports: [RoleHomeCardComponent],
  template: `
    <app-role-home-card
      title="Customer Portal"
      subtitle="Manage your profile and loan applications"
      roleLabel="CUSTOMER"
    />
  `,
})
export class CustomerHomePageComponent {}
