import { DatePipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Entry, Page } from '../api/model';
import { keepLast } from '../shared/keep-last';
import { LoadError } from '../shared/load-error';
import { MoneyPipe } from '../shared/money';
import { Pager } from '../shared/pager';

@Component({
  selector: 'app-statement-page',
  imports: [DatePipe, LoadError, MoneyPipe, Pager, RouterLink],
  template: `
    <h1>Statement of account {{ account() }}</h1>
    <p><a routerLink="/">Send money</a></p>
    <section class="sheet">
      @if (entries.statusCode() === 404) {
        <p>You have no account with this number.</p>
      } @else if (entries.error()) {
        <app-load-error (retry)="entries.reload()" />
      } @else if (shown(); as current) {
        <table class="ledger" role="table">
          <thead role="rowgroup">
            <tr role="row">
              <th scope="col" role="columnheader">What</th>
              <th scope="col" role="columnheader">When</th>
              <th scope="col" role="columnheader" class="amount">Amount</th>
              <th scope="col" role="columnheader" class="amount">Balance</th>
            </tr>
          </thead>
          <tbody role="rowgroup">
            @for (entry of current.content; track $index) {
              <tr role="row" [style.--row]="$index">
                <td role="cell" class="lead">
                  @if (!entry.transferId) {
                    Opening deposit
                  } @else if (entry.amountCents < 0) {
                    <a [routerLink]="['/transfers', entry.transferId]">Money sent</a>
                  } @else {
                    Money received
                  }
                </td>
                <td role="cell" class="detail">{{ entry.createdAt | date: 'MMM d, y, HH:mm' }}</td>
                <td role="cell" class="amount value" [class.incoming]="entry.amountCents > 0">
                  {{ entry.amountCents | money }}
                </td>
                <td role="cell" class="amount side">
                  <span class="label">Balance</span> {{ entry.balanceAfterCents | money }}
                </td>
              </tr>
            }
          </tbody>
        </table>
        <app-pager [(page)]="page" [totalPages]="current.totalPages" label="Statement pages" />
      }
    </section>
  `,
  styles: `
    .sheet {
      margin-top: 1.75rem;
    }

    .ledger {
      margin-top: 0;
    }

    .incoming {
      color: var(--arrived);
    }
  `,
})
export class StatementPage {
  readonly account = input.required<string>();

  protected readonly page = signal(0);
  protected readonly entries = httpResource<Page<Entry>>(() => ({
    url: `/api/v1/accounts/${encodeURIComponent(this.account())}/entries`,
    params: { page: this.page() },
  }));
  protected readonly shown = keepLast(this.entries);
}
