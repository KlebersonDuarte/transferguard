import { TransferStatus, TransferStep } from '../api/model';
import { heldSeconds, isQuick, journeyOf } from './journey';

function after(toStatus: TransferStatus, ...reasonCodes: string[]) {
  return journeyOf([{ fromStatus: null, toStatus, reasonCodes, occurredAt: '' }]);
}

describe('journeyOf', () => {
  it.each<[TransferStatus, string, boolean]>([
    ['PENDING_RESERVATION', 'source', true],
    ['PENDING_RISK', 'hold', true],
    ['SETTLING', 'hold', true],
    ['RELEASING', 'hold', true],
    ['COMPLETED', 'destination', false],
    ['DECLINED', 'source', false],
    ['EXPIRED', 'source', false],
  ])('%s keeps the money at the %s', (status, place, moving) => {
    expect(after(status)).toMatchObject({ place, moving });
  });

  it('explains every reason of a decline', () => {
    const { explanation } = after('DECLINED', 'AMOUNT_LIMIT_EXCEEDED', 'NIGHT_LIMIT_EXCEEDED');

    expect(explanation).toContain('limit for one transfer');
    expect(explanation).toContain('night limit');
  });
});

describe('time on hold', () => {
  const start = Date.parse('2026-12-22T12:00:00Z');

  function step(toStatus: TransferStatus, millis: number): TransferStep {
    const occurredAt = new Date(start + millis).toISOString();
    return { fromStatus: null, toStatus, reasonCodes: [], occurredAt };
  }

  it('keeps counting until the transfer finishes', () => {
    const held = [step('PENDING_RESERVATION', 0), step('PENDING_RISK', 1_000)];

    expect(heldSeconds(held.slice(0, 1), start)).toBeNull();
    expect(heldSeconds(held, start + 13_000)).toBe(12);
    expect(heldSeconds([...held, step('EXPIRED', 31_000)], start + 90_000)).toBe(30);
  });

  it('separates a quick transfer from one that waited', () => {
    expect(isQuick([step('PENDING_RESERVATION', 0), step('COMPLETED', 400)])).toBe(true);
    expect(isQuick([step('PENDING_RESERVATION', 0), step('EXPIRED', 30_000)])).toBe(false);
    expect(isQuick([step('PENDING_RESERVATION', 0)])).toBe(false);
  });
});
