import { Component, input } from '@angular/core';
import { Rosette } from '../note/rosette';

@Component({
  selector: 'app-empty-state',
  imports: [Rosette],
  template: `
    <app-rosette [seed]="title()" [lines]="7" />
    <div>
      <strong>{{ title() }}</strong>
      <p><ng-content /></p>
    </div>
  `,
  styles: `
    :host {
      display: flex;
      flex-wrap: wrap;
      gap: 0.75rem 1.5rem;
      align-items: center;
      padding: 1rem 0 0.25rem;
    }

    app-rosette {
      flex: none;
      width: 6.5rem;
      opacity: 0.55;
    }

    div {
      flex: 1 1 12rem;
    }

    strong {
      font-family: var(--display);
      font-size: 1.1rem;
      font-weight: 620;
    }

    p {
      margin: 0.2rem 0 0;
      color: var(--muted);
    }
  `,
})
export class EmptyState {
  readonly title = input.required<string>();
}
