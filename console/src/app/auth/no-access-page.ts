import { Component } from '@angular/core';
import { EmptyState } from '../shared/empty-state';

@Component({
  selector: 'app-no-access-page',
  imports: [EmptyState],
  template: `
    <h1>Your user has no access here</h1>
    <app-empty-state title="No role yet">
      Ask an administrator to make you a customer or an operator, then sign in again.
    </app-empty-state>
  `,
})
export class NoAccessPage {}
