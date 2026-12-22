import { DatePipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { isFinal, Page, Transfer } from '../api/model';
import { keepLast } from '../shared/keep-last';
import { LoadError } from '../shared/load-error';
import { MoneyPipe } from '../shared/money';
import { Pager } from '../shared/pager';
import { describeStatus } from '../shared/wording';

@Component({
  selector: 'app-transfer-list',
  imports: [DatePipe, LoadError, MoneyPipe, Pager, RouterLink],
  template: `
    <h2>Your transfers</h2>
    @if (transfers.error()) {
      <app-load-error (retry)="transfers.reload()" />
    } @else if (shown(); as current) {
      @if (current.totalElements === 0) {
        <p>Nothing sent yet. Your first transfer will appear here.</p>
      } @else {
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th scope="col">When</th>
                <th scope="col">To account</th>
                <th scope="col">Result</th>
                <th scope="col" class="amount">Amount</th>
              </tr>
            </thead>
            <tbody>
              @for (transfer of current.content; track transfer.id) {
                <tr>
                  <td>
                    <a [routerLink]="['/transfers', transfer.id]">
                      {{ transfer.requestedAt | date: 'MMM d, HH:mm' }}
                    </a>
                  </td>
                  <td>{{ transfer.destinationAccountNumber }}</td>
                  <td>
                    <span [class.moving]="!isFinal(transfer.status)">
                      {{ describeStatus(transfer.status) }}
                    </span>
                  </td>
                  <td class="amount">{{ transfer.amountCents | money }}</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        <app-pager [(page)]="page" [totalPages]="current.totalPages" label="Transfer pages" />
      }
    }
  `,
  styles: `
    .moving {
      display: inline-block;
      padding: 0.1rem 0.4rem;
      background: var(--moving);
      border-radius: 2px;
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
  protected readonly isFinal = isFinal;
  protected readonly describeStatus = describeStatus;
}
