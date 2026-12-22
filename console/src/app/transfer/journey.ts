import { isFinal, TransferStep } from '../api/model';
import { describeReason } from '../shared/wording';

const QUICK_MILLIS = 2_000;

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

export function isQuick(steps: TransferStep[]): boolean {
  const last = steps.at(-1);
  return !!last && isFinal(last.toStatus) && millisBetween(steps[0], last) < QUICK_MILLIS;
}

export function heldSeconds(steps: TransferStep[], now: number): number | null {
  const held = steps.find((step) => step.toStatus === 'PENDING_RISK');
  const last = steps.at(-1);
  if (!held || !last) {
    return null;
  }
  const end = isFinal(last.toStatus) ? Date.parse(last.occurredAt) : now;
  return Math.max(0, (end - Date.parse(held.occurredAt)) / 1000);
}

function millisBetween(first: TransferStep, last: TransferStep): number {
  return Date.parse(last.occurredAt) - Date.parse(first.occurredAt);
}

function moving(place: Place, headline: string, explanation: string): Journey {
  return { place, moving: true, headline, explanation };
}

function settled(place: Place, headline: string, explanation: string): Journey {
  return { place, moving: false, headline, explanation };
}
