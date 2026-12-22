import { DatePipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, signal } from '@angular/core';
import { Page, StuckTransfer } from '../api/model';
import { keepLast } from '../shared/keep-last';
import { LoadError } from '../shared/load-error';
import { Pager } from '../shared/pager';
import { describeStatus } from '../shared/wording';

@Component({
  selector: 'app-stuck-transfers',
  imports: [DatePipe, LoadError, Pager],
  template: `
    <h2>Transfers that need attention</h2>
    @if (transfers.error()) {
      <app-load-error (retry)="transfers.reload()" />
    } @else if (shown(); as current) {
      @if (current.totalElements === 0) {
        <p>
          None. Transfers appear here after three failed attempts to deliver or return the money.
        </p>
      } @else {
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th scope="col">Requested</th>
                <th scope="col">Transfer</th>
                <th scope="col">Status</th>
                <th scope="col" class="amount">Attempts</th>
              </tr>
            </thead>
            <tbody>
              @for (transfer of current.content; track transfer.id) {
                <tr>
                  <td>{{ transfer.requestedAt | date: 'MMM d, HH:mm:ss' }}</td>
                  <td>{{ transfer.id }}</td>
                  <td>{{ describeStatus(transfer.status) }}</td>
                  <td class="amount">{{ transfer.attempts }}</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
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
  protected readonly describeStatus = describeStatus;
}
