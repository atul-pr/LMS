import { Component } from '@angular/core';
import { RoleHomeCardComponent } from '../../../../shared/components/role-home-card/role-home-card.component';

@Component({
  selector: 'app-admin-home-page',
  imports: [RoleHomeCardComponent],
  template: `
    <app-role-home-card
      title="Administration Console"
      subtitle="Platform oversight, audit visibility, and system configuration"
      roleLabel="ADMIN"
    />
  `,
})
export class AdminHomePageComponent {}
