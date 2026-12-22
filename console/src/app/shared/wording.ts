import { TransferStatus } from '../api/model';

const STATUS: Record<TransferStatus, string> = {
  PENDING_RESERVATION: 'Checking balance',
  PENDING_RISK: 'Checking risk',
  SETTLING: 'Delivering',
  RELEASING: 'Returning',
  COMPLETED: 'Completed',
  DECLINED: 'Declined',
  EXPIRED: 'Expired',
};

const STEP: Record<TransferStatus, string> = {
  PENDING_RESERVATION: 'Request accepted',
  PENDING_RISK: 'Money put on hold',
  SETTLING: 'Approved by the risk rules',
  RELEASING: 'Hold cancelled',
  COMPLETED: 'Money delivered',
  DECLINED: 'Transfer declined',
  EXPIRED: 'Money back in your account',
};

const REASONS: Record<string, string> = {
  SOURCE_ACCOUNT_UNAVAILABLE: 'Your account cannot send money right now.',
  DESTINATION_ACCOUNT_UNAVAILABLE: 'The destination account does not exist or is blocked.',
  INSUFFICIENT_FUNDS: 'The available balance is lower than the amount.',
  AMOUNT_LIMIT_EXCEEDED: 'The amount is above the limit for one transfer.',
  NIGHT_LIMIT_EXCEEDED: 'The amount is above the night limit.',
  FREQUENCY_LIMIT_EXCEEDED: 'This account made too many transfers in a few minutes.',
  PROCESSING_TIMEOUT: 'The checks took too long, so the transfer was cancelled.',
};

export function describeStatus(status: TransferStatus): string {
  return STATUS[status];
}

export function describeStep(status: TransferStatus): string {
  return STEP[status];
}

export function describeReason(code: string): string {
  return REASONS[code] ?? 'The transfer was refused.';
}
