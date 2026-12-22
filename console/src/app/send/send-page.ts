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
      <section>
        @if (accounts.error()) {
          <h1 class="unseen">Send money</h1>
          <app-load-error (retry)="accounts.reload()" />
        } @else if (selected(); as account) {
          <app-account-summary [account]="account" />
          <app-transfer-form
            [accounts]="accounts.value() ?? []"
            (sourceChanged)="source.set($event)"
            (accepted)="follow($event)"
          />
        } @else if (accounts.hasValue()) {
          <h1>No account yet</h1>
          <p>You have no account yet, so there is nothing to send from.</p>
        }
      </section>
      <app-transfer-list class="sheet" />
    </div>
  `,
  styles: `
    .columns {
      display: grid;
      grid-template-columns: minmax(0, 5fr) minmax(0, 7fr);
      gap: clamp(2rem, 5vw, 4rem);
      align-items: start;
    }

    app-transfer-form {
      margin-top: 1.75rem;
    }

    app-transfer-list {
      display: block;
    }

    @media (max-width: 60rem) {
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
