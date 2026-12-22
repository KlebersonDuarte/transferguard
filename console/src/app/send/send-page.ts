import { httpResource } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Account, Transfer } from '../api/model';
import { LoadError } from '../shared/load-error';
import { AccountSummary } from './account-summary';
import { TransferForm } from './transfer-form';
import { TransferList } from './transfer-list';

@Component({
  selector: 'app-send-page',
  imports: [AccountSummary, LoadError, TransferForm, TransferList],
  template: `
    <div class="columns">
      <section class="slip">
        @if (accounts.error()) {
          <app-load-error (retry)="accounts.reload()" />
        } @else if (selected(); as account) {
          <app-account-summary [account]="account" />
          <app-transfer-form
            [accounts]="accounts.value() ?? []"
            (sourceChanged)="source.set($event)"
            (accepted)="follow($event)"
          />
        } @else if (accounts.hasValue()) {
          <p>You have no account yet, so there is nothing to send from.</p>
        }
      </section>
      <app-transfer-list />
    </div>
  `,
  styles: `
    .columns {
      display: grid;
      grid-template-columns: minmax(0, 5fr) minmax(0, 7fr);
      gap: clamp(2rem, 6vw, 5rem);
      align-items: start;
    }

    .slip {
      padding: clamp(1.25rem, 3vw, 2rem);
      background: var(--surface);
      border-radius: 6px;
    }

    app-transfer-form {
      display: block;
      margin-top: 2rem;
    }

    @media (max-width: 52rem) {
      .columns {
        grid-template-columns: minmax(0, 1fr);
      }
    }
  `,
})
export class SendPage {
  private readonly router = inject(Router);

  protected readonly accounts = httpResource<Account[]>(() => '/api/v1/accounts');
  protected readonly source = signal('');
  protected readonly selected = computed(() => {
    const accounts = this.accounts.hasValue() ? this.accounts.value() : [];
    return accounts.find((account) => account.number === this.source()) ?? accounts[0];
  });

  protected follow(transfer: Transfer): void {
    void this.router.navigate(['/transfers', transfer.id]);
  }
}
