import { Component, input, model } from '@angular/core';

@Component({
  selector: 'app-pager',
  template: `
    @if (totalPages() > 1) {
      <nav [attr.aria-label]="label()">
        <button type="button" [disabled]="page() === 0" (click)="page.set(page() - 1)">
          Newer
        </button>
        <span>Page {{ page() + 1 }} of {{ totalPages() }}</span>
        <button
          type="button"
          [disabled]="page() + 1 >= totalPages()"
          (click)="page.set(page() + 1)"
        >
          Older
        </button>
      </nav>
    }
  `,
  styles: `
    nav {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem 1rem;
      margin-top: 1rem;
      color: var(--muted);
    }
  `,
})
export class Pager {
  readonly page = model.required<number>();
  readonly totalPages = input.required<number>();
  readonly label = input.required<string>();
}
