import { DatePipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Transfer, TransferStep } from '../api/model';
import { TransferProgress } from '../api/transfer-progress';
import { BankNote } from '../note/bank-note';
import { Outcome } from '../note/seal';
import { LoadError } from '../shared/load-error';
import { formatCents } from '../shared/money';
import { describeStep } from '../shared/wording';
import { heldSeconds, isQuick, journeyOf } from './journey';

const CLOCK_TICK_MILLIS = 1_000;

@Component({
  selector: 'app-transfer-page',
  imports: [BankNote, DatePipe, LoadError, RouterLink],
  templateUrl: './transfer-page.html',
  styleUrl: './transfer-page.css',
})
export class TransferPage {
  private readonly progress = inject(TransferProgress);

  readonly id = input.required<string>();

  protected readonly transfer = httpResource<Transfer>(
    () => `/api/v1/transfers/${encodeURIComponent(this.id())}`,
  );
  protected readonly live = rxResource({
    params: () => (this.transfer.hasValue() ? this.transfer.value().id : undefined),
    stream: ({ params }) => this.progress.watch(params),
    defaultValue: { steps: [], interrupted: false },
  });
  protected readonly steps = computed(() => this.live.value().steps);
  protected readonly journey = computed(() => journeyOf(this.steps()));
  protected readonly amount = computed(() =>
    this.transfer.hasValue() ? formatCents(this.transfer.value().amountCents) : '',
  );
  protected readonly outcome = computed<Outcome | undefined>(() => {
    const { moving, place } = this.journey();
    return moving ? undefined : place === 'destination' ? 'arrived' : 'returned';
  });
  protected readonly quick = computed(() => isQuick(this.steps()));
  protected readonly heldFor = computed(() => {
    const seconds = heldSeconds(this.steps(), this.now());
    const digits = this.journey().moving ? 0 : 1;
    return seconds === null ? '' : `for ${seconds.toFixed(digits)} s`;
  });
  protected readonly describeStep = describeStep;
  private readonly now = signal(Date.now());

  constructor() {
    effect((onCleanup) => {
      if (this.journey().place === 'hold') {
        const clock = setInterval(() => this.now.set(Date.now()), CLOCK_TICK_MILLIS);
        onCleanup(() => clearInterval(clock));
      }
    });
  }

  protected secondsSinceStart(step: TransferStep): string {
    const elapsed = Date.parse(step.occurredAt) - Date.parse(this.steps()[0].occurredAt);
    return (elapsed / 1000).toFixed(2);
  }
}
