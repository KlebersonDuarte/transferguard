import { DatePipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, signal } from '@angular/core';
import { Page, StuckTransfer } from '../api/model';
import { EmptyState } from '../shared/empty-state';
import { keepLast } from '../shared/keep-last';
import { LoadError } from '../shared/load-error';
import { Pager } from '../shared/pager';
import { StatusMark } from '../shared/status-mark';

@Component({
  selector: 'app-stuck-transfers',
  imports: [DatePipe, EmptyState, LoadError, Pager, StatusMark],
  template: `
    <h2>Transfers that need attention</h2>
    @if (transfers.error()) {
      <app-load-error (retry)="transfers.reload()" />
    } @else if (shown(); as current) {
      @if (current.totalElements === 0) {
        <app-empty-state title="No transfer needs attention">
          Transfers appear here after three failed attempts to deliver or return the money.
        </app-empty-state>
      } @else {
        <table class="ledger" role="table">
          <thead role="rowgroup">
            <tr role="row">
              <th scope="col" role="columnheader">Transfer</th>
              <th scope="col" role="columnheader">Status</th>
              <th scope="col" role="columnheader">Requested</th>
              <th scope="col" role="columnheader" class="amount">Attempts</th>
            </tr>
          </thead>
          <tbody role="rowgroup">
            @for (transfer of current.content; track transfer.id) {
              <tr role="row" [style.--row]="$index">
                <td role="cell" class="lead">{{ transfer.id }}</td>
                <td role="cell" class="detail"><app-status-mark [status]="transfer.status" /></td>
                <td role="cell" class="side">
                  {{ transfer.requestedAt | date: 'MMM d, HH:mm:ss' }}
                </td>
                <td role="cell" class="amount value">
                  {{ transfer.attempts }} <span class="label">attempts</span>
                </td>
              </tr>
            }
          </tbody>
        </table>
        <app-pager
          [(page)]="page"
          [totalPages]="current.totalPages"
          label="Pages of transfers that need attention"
        />
      }
    }
  `,
})
export class StuckTransfers {
  protected readonly page = signal(0);
  protected readonly transfers = httpResource<Page<StuckTransfer>>(() => ({
    url: '/api/v1/operations/transfers',
    params: { page: this.page(), size: 10 },
  }));
  protected readonly shown = keepLast(this.transfers);
}
