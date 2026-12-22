import { TestBed } from '@angular/core/testing';
import { lastValueFrom, toArray } from 'rxjs';
import { Session } from '../auth/session';
import { TransferStatus } from './model';
import { TransferProgress } from './transfer-progress';

function answer(firstId: number, ...statuses: TransferStatus[]): Response {
  const events = statuses.map(
    (toStatus, index) => `id:${firstId + index}\ndata:${JSON.stringify({ toStatus })}\n\n`,
  );
  return new Response(events.join(''));
}

describe('TransferProgress', () => {
  const fetchMock = vi.fn<typeof fetch>();

  beforeEach(() => {
    vi.useFakeTimers();
    vi.stubGlobal('fetch', fetchMock.mockReset());
    TestBed.configureTestingModule({
      providers: [{ provide: Session, useValue: { token: async () => 'token' } }],
    });
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it('continues from the last step after losing the connection', async () => {
    fetchMock
      .mockResolvedValueOnce(answer(1, 'PENDING_RESERVATION', 'PENDING_RISK'))
      .mockRejectedValueOnce(new TypeError('network'))
      .mockResolvedValueOnce(answer(3, 'SETTLING', 'COMPLETED'));

    const progress = lastValueFrom(
      TestBed.inject(TransferProgress).watch('some-id').pipe(toArray()),
    );
    await vi.runAllTimersAsync();
    const updates = await progress;

    expect(updates.at(-1)?.steps.map((step) => step.toStatus)).toEqual([
      'PENDING_RESERVATION',
      'PENDING_RISK',
      'SETTLING',
      'COMPLETED',
    ]);
    expect(updates.some((update) => update.interrupted)).toBe(true);
    expect(
      fetchMock.mock.calls.map(([, init]) => new Headers(init?.headers).get('Last-Event-ID')),
    ).toEqual(['0', '2', '2']);
  });

  it('stops asking when nobody is watching', async () => {
    fetchMock.mockImplementation(async () => answer(1, 'PENDING_RESERVATION'));

    const watching = TestBed.inject(TransferProgress).watch('some-id').subscribe();
    await vi.advanceTimersByTimeAsync(100);
    watching.unsubscribe();
    await vi.runAllTimersAsync();

    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
});
