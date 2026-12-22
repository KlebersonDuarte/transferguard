import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Account } from '../api/model';
import { formatCents, MoneyPipe } from '../shared/money';

@Component({
  selector: 'app-account-summary',
  imports: [MoneyPipe, RouterLink],
  template: `
    <h1 class="fit" [style.--chars]="available().length">{{ available() }}</h1>
    <p>
      available in account {{ account().number }}.
      <a [routerLink]="['/statement', account().number]">See statement</a>
    </p>
    @if (account().reservedCents > 0) {
      <div class="bar" aria-hidden="true"><i [style.width.%]="heldShare()"></i></div>
      <p>{{ account().reservedCents | money }} on hold for transfers in progress.</p>
    }
  `,
  styles: `
    :host {
      display: block;
      container-type: inline-size;
    }

    h1 {
      --largest: 3.25rem;
      --room: 100cqi;
    }

    p {
      margin: 0.35rem 0 0;
      color: var(--muted);
      overflow-wrap: anywhere;
    }

    .bar {
      height: 0.6rem;
      margin-top: 1rem;
      overflow: hidden;
      background: var(--intaglio);
      border-radius: 3px;
      animation: unroll 700ms var(--settle);
      transform-origin: left;
    }

    .bar i {
      display: block;
      height: 100%;
      min-width: 0.6rem;
      margin-left: auto;
      background: var(--hold);
      transition: width 500ms var(--settle);
    }

    @keyframes unroll {
      from {
        transform: scaleX(0);
      }
    }
  `,
})
export class AccountSummary {
  readonly account = input.required<Account>();
  protected readonly available = computed(() => formatCents(this.account().availableCents));
  protected readonly heldShare = computed(
    () => (100 * this.account().reservedCents) / this.account().balanceCents,
  );
}
