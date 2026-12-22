import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse, httpResource } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FailedMessage, Page } from '../api/model';
import { EmptyState } from '../shared/empty-state';
import { keepLast } from '../shared/keep-last';
import { LoadError } from '../shared/load-error';
import { Pager } from '../shared/pager';

@Component({
  selector: 'app-failed-messages',
  imports: [DatePipe, EmptyState, LoadError, Pager],
  templateUrl: './failed-messages.html',
  styleUrl: './failed-messages.css',
})
export class FailedMessages {
  private readonly http = inject(HttpClient);

  protected readonly page = signal(0);
  protected readonly status = signal<FailedMessage['status']>('OPEN');
  protected readonly messages = httpResource<Page<FailedMessage>>(() => ({
    url: '/api/v1/operations/dead-letters',
    params: { status: this.status(), page: this.page(), size: 10 },
  }));
  protected readonly shown = keepLast(this.messages);
  protected readonly replaying = signal('');
  protected readonly notice = signal('');

  protected show(status: FailedMessage['status']): void {
    this.status.set(status);
    this.page.set(0);
    this.notice.set('');
  }

  protected replay(message: FailedMessage): void {
    this.replaying.set(message.id);
    this.http.post(`/api/v1/operations/dead-letters/${message.id}/replay`, null).subscribe({
      next: () => this.finish('Message replayed. If it fails again, it returns to this list.'),
      error: (failure: HttpErrorResponse) =>
        this.finish(
          failure.status === 409
            ? 'This message was already replayed or cannot be replayed.'
            : 'The message was not replayed because the server did not answer. Try again.',
        ),
    });
  }

  private finish(notice: string): void {
    this.replaying.set('');
    this.notice.set(notice);
    this.messages.reload();
  }
}
