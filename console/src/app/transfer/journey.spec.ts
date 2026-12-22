import { TransferStatus } from '../api/model';
import { journeyOf } from './journey';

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
