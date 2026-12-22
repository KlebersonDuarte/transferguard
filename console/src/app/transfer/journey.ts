import { TransferStep } from '../api/model';
import { describeReason } from '../shared/wording';

export type Place = 'source' | 'hold' | 'destination';

export interface Journey {
  place: Place;
  moving: boolean;
  headline: string;
  explanation: string;
}

export function journeyOf(steps: TransferStep[]): Journey {
  const last = steps.at(-1);
  switch (last?.toStatus) {
    case 'PENDING_RISK':
      return moving(
        'hold',
        'is on hold',
        'The money is reserved while the risk rules are checked.',
      );
    case 'SETTLING':
      return moving('hold', 'is approved', 'The money is leaving the hold for the destination.');
    case 'RELEASING':
      return moving('hold', 'is coming back', 'The money is returning to your account.');
    case 'COMPLETED':
      return settled('destination', 'arrived', 'The money is in the destination account.');
    case 'DECLINED':
      return settled('source', 'was declined', last.reasonCodes.map(describeReason).join(' '));
    case 'EXPIRED':
      return settled('source', 'came back', last.reasonCodes.map(describeReason).join(' '));
    default:
      return moving('source', 'is starting', 'Your balance and the destination are being checked.');
  }
}

function moving(place: Place, headline: string, explanation: string): Journey {
  return { place, moving: true, headline, explanation };
}

function settled(place: Place, headline: string, explanation: string): Journey {
  return { place, moving: false, headline, explanation };
}
