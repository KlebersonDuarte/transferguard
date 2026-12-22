import { DatePipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Transfer, TransferStep } from '../api/model';
import { TransferProgress } from '../api/transfer-progress';
import { LoadError } from '../shared/load-error';
import { MoneyPipe } from '../shared/money';
import { describeStep } from '../shared/wording';
import { journeyOf } from './journey';

@Component({
  selector: 'app-transfer-page',
  imports: [DatePipe, LoadError, MoneyPipe, RouterLink],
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
  protected readonly describeStep = describeStep;

  protected secondsSinceStart(step: TransferStep): string {
    const elapsed = Date.parse(step.occurredAt) - Date.parse(this.steps()[0].occurredAt);
    return (elapsed / 1000).toFixed(2);
  }
}
