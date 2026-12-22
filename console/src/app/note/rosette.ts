import { Component, computed, input } from '@angular/core';
import { engrave } from './engraving';

@Component({
  selector: 'app-rosette',
  template: `
    <svg viewBox="-100 -100 200 200" aria-hidden="true">
      @for (path of engraving().outer; track $index) {
        <path class="outer" pathLength="1" [attr.d]="path" />
      }
      @for (path of engraving().inner; track $index) {
        <path class="inner" pathLength="1" [attr.d]="path" />
      }
    </svg>
  `,
  styles: `
    :host,
    svg {
      display: block;
    }

    svg {
      width: 100%;
      height: 100%;
      overflow: visible;
    }

    path {
      fill: none;
      stroke-width: var(--engraving-width, 0.9);
      stroke-dasharray: 1;
      animation: engrave 1.1s cubic-bezier(0.5, 0, 0.2, 1) backwards;
    }

    .outer {
      stroke: var(--engraving, var(--intaglio));
    }

    .inner {
      stroke: var(--overprint, var(--rose));
      animation-delay: 160ms;
    }

    @keyframes engrave {
      from {
        stroke-dashoffset: 1;
      }
    }
  `,
})
export class Rosette {
  readonly seed = input.required<string>();
  readonly lines = input(10);
  protected readonly engraving = computed(() => engrave(this.seed(), this.lines()));
}
