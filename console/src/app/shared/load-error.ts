import { Component, output } from '@angular/core';

@Component({
  selector: 'app-load-error',
  template: `
    <p role="alert">
      The server did not answer.
      <button type="button" (click)="retry.emit()">Try again</button>
    </p>
  `,
})
export class LoadError {
  readonly retry = output();
}
