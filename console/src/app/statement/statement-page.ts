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
    @if (entries.statusCode() === 404) {
      <p>You have no account with this number.</p>
    } @else if (entries.error()) {
      <app-load-error (retry)="entries.reload()" />
    } @else if (shown(); as current) {
      <div class="scroll">
        <table>
          <thead>
            <tr>
              <th scope="col">When</th>
              <th scope="col">What</th>
              <th scope="col" class="amount">Amount</th>
              <th scope="col" class="amount">Balance</th>
            </tr>
          </thead>
          <tbody>
            @for (entry of current.content; track $index) {
              <tr>
                <td>{{ entry.createdAt | date: 'MMM d, y, HH:mm' }}</td>
                <td>
                  @if (!entry.transferId) {
                    Opening deposit
                  } @else if (entry.amountCents < 0) {
                    <a [routerLink]="['/transfers', entry.transferId]">Money sent</a>
                  } @else {
                    Money received
                  }
                </td>
                <td class="amount">{{ entry.amountCents | money }}</td>
                <td class="amount">{{ entry.balanceAfterCents | money }}</td>
              </tr>
            }
          </tbody>
        </table>
      </div>
      <app-pager [(page)]="page" [totalPages]="current.totalPages" label="Statement pages" />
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
