import { Component, computed, input } from '@angular/core';
import { TransferStatus } from '../api/model';
import { describeStatus } from './wording';

@Component({
  selector: 'app-status-mark',
  template: `
    <svg viewBox="0 0 16 16" aria-hidden="true">
      @switch (kind()) {
        @case ('arrived') {
          <path d="M3 8.5 6.5 12 13 4.5" />
        }
        @case ('returned') {
          <path d="M6 3 2.5 6.5 6 10M3 6.5h6.5a3.2 3.2 0 0 1 0 6.5H7" />
        }
        @default {
          <path d="M3 3v10M13 3v10M6 8h4" />
        }
      }
    </svg>
    {{ text() }}
  `,
  styles: `
    :host {
      display: inline-flex;
      gap: 0.4rem;
      align-items: center;
      font-weight: 560;
      color: var(--returned);
    }

    :host(.arrived) {
      color: var(--arrived);
    }

    :host(.moving) {
      padding: 0.1rem 0.55rem 0.1rem 0.4rem;
      color: var(--ink);
      background: var(--hold);
      border-radius: 3px;
    }

    svg {
      flex: none;
      width: 1rem;
      height: 1rem;
      fill: none;
      stroke: currentColor;
      stroke-linecap: round;
      stroke-linejoin: round;
      stroke-width: 2;
    }
  `,
  host: { '[class]': 'kind()' },
})
export class StatusMark {
  readonly status = input.required<TransferStatus>();
  protected readonly text = computed(() => describeStatus(this.status()));
  protected readonly kind = computed(() => {
    switch (this.status()) {
      case 'COMPLETED':
        return 'arrived';
      case 'DECLINED':
      case 'EXPIRED':
        return 'returned';
      default:
        return 'moving';
    }
  });
}
