import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { Account, Transfer, TransferOrder } from '../api/model';
import { BankNote } from '../note/bank-note';
import { parseCents } from '../shared/money';

function amount(control: AbstractControl<string>): ValidationErrors | null {
  return parseCents(control.value) === null ? { amount: true } : null;
}

@Component({
  selector: 'app-transfer-form',
  imports: [BankNote, ReactiveFormsModule],
  templateUrl: './transfer-form.html',
  styleUrl: './transfer-form.css',
})
export class TransferForm {
  private readonly http = inject(HttpClient);

  readonly accounts = input.required<Account[]>();
  readonly sourceChanged = output<string>();
  readonly accepted = output<Transfer>();

  protected readonly form = inject(NonNullableFormBuilder).group({
    source: '',
    destination: ['', [Validators.required, Validators.pattern(/^\s*\d{1,20}\s*$/)]],
    amount: ['', amount],
  });
  protected readonly submitted = signal(false);
  protected readonly sending = signal(false);
  protected readonly problem = signal('');

  private readonly typed = toSignal(this.form.valueChanges, { initialValue: this.form.value });
  protected readonly draft = computed(() => {
    const { source = '', destination = '', amount = '' } = this.typed();
    return { source, destination: destination.trim(), amountCents: parseCents(amount) ?? 0 };
  });

  private idempotencyKey = crypto.randomUUID();

  constructor() {
    effect(() => {
      if (!this.form.controls.source.value) {
        this.form.controls.source.setValue(this.accounts()[0].number);
      }
    });
    this.form.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => {
      this.idempotencyKey = crypto.randomUUID();
      this.problem.set('');
    });
    this.form.controls.source.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe((account) => this.sourceChanged.emit(account));
  }

  protected send(): void {
    this.submitted.set(true);
    if (this.form.invalid || this.sending()) {
      return;
    }
    const { source, destination, amount } = this.form.getRawValue();
    const order: TransferOrder = {
      sourceAccountNumber: source,
      destinationAccountNumber: destination.trim(),
      amountCents: parseCents(amount) ?? 0,
    };
    this.sending.set(true);
    this.problem.set('');
    this.http
      .post<Transfer>('/api/v1/transfers', order, {
        headers: { 'Idempotency-Key': this.idempotencyKey },
      })
      .subscribe({
        next: (transfer) => this.accepted.emit(transfer),
        error: (failure: HttpErrorResponse) => {
          this.sending.set(false);
          this.problem.set(describe(failure));
        },
      });
  }
}

function describe(failure: HttpErrorResponse): string {
  if (failure.error?.code === 'SAME_ACCOUNT') {
    return 'Choose a destination different from your own account.';
  }
  if (failure.status >= 400 && failure.status < 500) {
    return 'The transfer was not accepted. Check the account and the amount.';
  }
  return 'The server did not answer. Send again without changing anything: the money leaves only once.';
}
