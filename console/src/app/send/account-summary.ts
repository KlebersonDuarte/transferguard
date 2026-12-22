import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Account } from '../api/model';
import { MoneyPipe } from '../shared/money';

@Component({
  selector: 'app-account-summary',
  imports: [MoneyPipe, RouterLink],
  template: `
    <h1>{{ account().availableCents | money }}</h1>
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
    h1 {
      margin: 0;
    }

    p {
      margin: 0.25rem 0 0;
      color: var(--muted);
    }

    .bar {
      height: 0.5rem;
      margin-top: 1rem;
      border-radius: 2px;
      background: var(--action);
      overflow: hidden;
    }

    .bar i {
      display: block;
      height: 100%;
      min-width: 0.5rem;
      margin-left: auto;
      background: var(--moving);
    }
  `,
})
export class AccountSummary {
  readonly account = input.required<Account>();
  protected readonly heldShare = computed(
    () => (100 * this.account().reservedCents) / this.account().balanceCents,
  );
}
