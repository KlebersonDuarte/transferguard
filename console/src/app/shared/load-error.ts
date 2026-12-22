import { Component, output } from '@angular/core';

@Component({
  selector: 'app-load-error',
  template: `
    <div role="alert">
      <p>The server did not answer.</p>
      <button type="button" (click)="retry.emit()">Try again</button>
    </div>
  `,
  styles: `
    div {
      display: flex;
      flex-wrap: wrap;
      gap: 0.75rem 1.25rem;
      align-items: center;
      padding: 0.85rem 1rem;
      margin-top: 1rem;
      background: color-mix(in srgb, var(--problem) 8%, var(--sheet));
      border-left: 4px solid var(--problem);
      border-radius: 3px;
      animation: print 320ms var(--settle);
    }

    p {
      margin: 0 auto 0 0;
    }
  `,
})
export class LoadError {
  readonly retry = output();
}
