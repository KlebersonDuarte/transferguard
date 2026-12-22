import { DatePipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Page, Transfer } from '../api/model';
import { Rosette } from '../note/rosette';
import { EmptyState } from '../shared/empty-state';
import { keepLast } from '../shared/keep-last';
import { LoadError } from '../shared/load-error';
import { MoneyPipe } from '../shared/money';
import { Pager } from '../shared/pager';
import { StatusMark } from '../shared/status-mark';

@Component({
  selector: 'app-transfer-list',
  imports: [DatePipe, EmptyState, LoadError, MoneyPipe, Pager, Rosette, RouterLink, StatusMark],
  template: `
    <h2>Your transfers</h2>
    @if (transfers.error()) {
      <app-load-error (retry)="transfers.reload()" />
    } @else if (shown(); as current) {
      @if (current.totalElements === 0) {
        <app-empty-state title="Nothing sent yet">
          Your first transfer will appear here.
        </app-empty-state>
      } @else {
        <table class="ledger" role="table">
          <thead role="rowgroup">
            <tr role="row">
              <th scope="col" role="columnheader">To account</th>
              <th scope="col" role="columnheader">Result</th>
              <th scope="col" role="columnheader">When</th>
              <th scope="col" role="columnheader" class="amount">Amount</th>
            </tr>
          </thead>
          <tbody role="rowgroup">
            @for (transfer of current.content; track transfer.id) {
              <tr role="row" [style.--row]="$index">
                <td role="cell" class="lead">
                  <div class="recipient">
                    <app-rosette [seed]="transfer.id" [lines]="4" />
                    <a [routerLink]="['/transfers', transfer.id]">
                      {{ transfer.destinationAccountNumber }}
                    </a>
                  </div>
                </td>
                <td role="cell" class="detail"><app-status-mark [status]="transfer.status" /></td>
                <td role="cell" class="side">{{ transfer.requestedAt | date: 'MMM d, HH:mm' }}</td>
                <td role="cell" class="amount value">{{ transfer.amountCents | money }}</td>
              </tr>
            }
          </tbody>
        </table>
        <app-pager [(page)]="page" [totalPages]="current.totalPages" label="Transfer pages" />
      }
    }
  `,
  styles: `
    .recipient {
      display: flex;
      gap: 0.75rem;
      align-items: center;
    }

    app-rosette {
      --engraving-width: 3;

      flex: none;
      width: 2.25rem;
      transition: rotate 600ms var(--settle);
    }

    tr:hover app-rosette {
      rotate: 45deg;
    }
  `,
})
export class TransferList {
  protected readonly page = signal(0);
  protected readonly transfers = httpResource<Page<Transfer>>(() => ({
    url: '/api/v1/transfers',
    params: { page: this.page(), size: 10 },
  }));
  protected readonly shown = keepLast(this.transfers);
}
