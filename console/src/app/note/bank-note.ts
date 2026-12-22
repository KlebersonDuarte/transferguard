import { Component, computed, input } from '@angular/core';
import { formatCents } from '../shared/money';
import { Rosette } from './rosette';
import { Outcome, Seal } from './seal';

@Component({
  selector: 'app-bank-note',
  imports: [Rosette, Seal],
  template: `
    <div class="paper">
      <div class="medallion">
        <app-rosette [seed]="seed()" [lines]="12" />
        @if (outcome(); as outcome) {
          <app-seal [outcome]="outcome" />
        }
      </div>
      <app-rosette class="ghost" [seed]="seed()" [lines]="6" />
      <span class="thread"></span>
      <span class="parties">
        <span>{{ source() }}</span>
        <span>to {{ destination() || 'account' }}</span>
      </span>
      <strong class="fit" [style.--chars]="amount().length">{{ amount() }}</strong>
    </div>
  `,
  styleUrl: './bank-note.css',
  host: { 'aria-hidden': 'true' },
})
export class BankNote {
  readonly amountCents = input.required<number>();
  readonly source = input.required<string>();
  readonly destination = input.required<string>();
  readonly seed = input.required<string>();
  readonly outcome = input<Outcome>();
  protected readonly amount = computed(() => formatCents(this.amountCents()));
}
