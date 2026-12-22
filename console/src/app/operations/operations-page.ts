import { Component } from '@angular/core';
import { FailedMessages } from './failed-messages';
import { StuckTransfers } from './stuck-transfers';

@Component({
  selector: 'app-operations-page',
  imports: [FailedMessages, StuckTransfers],
  template: `
    <h1>Operations</h1>
    <app-stuck-transfers />
    <app-failed-messages />
  `,
  styles: `
    app-stuck-transfers,
    app-failed-messages {
      display: block;
      margin-top: 3rem;
    }
  `,
})
export class OperationsPage {}
