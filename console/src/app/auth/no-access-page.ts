import { Component } from '@angular/core';

@Component({
  selector: 'app-no-access-page',
  template: `
    <h1>Your user has no access here</h1>
    <p>Ask an administrator to make you a customer or an operator, then sign in again.</p>
  `,
})
export class NoAccessPage {}
