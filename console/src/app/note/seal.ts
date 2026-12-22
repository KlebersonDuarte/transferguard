import { Component, input } from '@angular/core';

export type Outcome = 'arrived' | 'returned';

@Component({
  selector: 'app-seal',
  template: `
    <svg viewBox="0 0 24 24">
      @if (outcome() === 'arrived') {
        <path pathLength="1" d="M5 12.5 10 17.5 19 7" />
      } @else {
        <path pathLength="1" d="M9 5 4 10l5 5M4 10h10a5 5 0 0 1 0 10h-3" />
      }
    </svg>
  `,
  styles: `
    :host {
      display: grid;
      place-items: center;
      aspect-ratio: 1;
      color: white;
      background: var(--returned);
      border-radius: 50%;
      box-shadow: 0 0 0 4px rgb(255 255 255 / 75%);
      animation: press 380ms var(--settle) var(--seal-delay, 550ms) backwards;
    }

    :host(.arrived) {
      background: var(--arrived);
    }

    svg {
      width: 60%;
      fill: none;
      stroke: currentColor;
      stroke-linecap: round;
      stroke-linejoin: round;
      stroke-width: 2.6;
    }

    path {
      stroke-dasharray: 1;
      animation: write 380ms ease-out calc(var(--seal-delay, 550ms) + 200ms) backwards;
    }

    @keyframes press {
      from {
        opacity: 0;
        scale: 2.2;
      }
    }

    @keyframes write {
      from {
        stroke-dashoffset: 1;
      }
    }
  `,
  host: { '[class]': 'outcome()' },
})
export class Seal {
  readonly outcome = input.required<Outcome>();
}
