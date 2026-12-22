import { inject, Injectable } from '@angular/core';
import { Observable, Subscriber } from 'rxjs';
import { Session } from '../auth/session';
import { readEvents } from './event-stream';
import { isFinal, TransferStep } from './model';

export interface Progress {
  steps: TransferStep[];
  interrupted: boolean;
}

const RECONNECTION_DELAY_MILLIS = 1_000;

@Injectable({ providedIn: 'root' })
export class TransferProgress {
  private readonly session = inject(Session);

  watch(transferId: string): Observable<Progress> {
    return new Observable((subscriber) => {
      const connection = new AbortController();
      void this.follow(transferId, subscriber, connection.signal);
      return () => connection.abort();
    });
  }

  private async follow(
    transferId: string,
    subscriber: Subscriber<Progress>,
    signal: AbortSignal,
  ): Promise<void> {
    let steps: TransferStep[] = [];
    while (!signal.aborted) {
      try {
        const body = await this.open(transferId, steps.length, signal);
        subscriber.next({ steps, interrupted: false });
        for await (const event of readEvents(body)) {
          const step: TransferStep = JSON.parse(event.data);
          steps = [...steps, step];
          subscriber.next({ steps, interrupted: false });
          if (isFinal(step.toStatus)) {
            subscriber.complete();
            return;
          }
        }
      } catch {
        subscriber.next({ steps, interrupted: true });
      }
      await new Promise((resolve) => setTimeout(resolve, RECONNECTION_DELAY_MILLIS));
    }
  }

  private async open(transferId: string, lastStep: number, signal: AbortSignal) {
    const response = await fetch(`/api/v1/transfers/${transferId}/stream`, {
      headers: {
        Accept: 'text/event-stream',
        Authorization: `Bearer ${await this.session.token()}`,
        'Last-Event-ID': String(lastStep),
      },
      signal,
    });
    if (!response.ok || !response.body) {
      throw new Error(`The stream answered ${response.status}`);
    }
    return response.body;
  }
}
