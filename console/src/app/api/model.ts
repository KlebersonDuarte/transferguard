export type TransferStatus =
  | 'PENDING_RESERVATION'
  | 'PENDING_RISK'
  | 'SETTLING'
  | 'RELEASING'
  | 'COMPLETED'
  | 'DECLINED'
  | 'EXPIRED';

export interface Account {
  number: string;
  status: string;
  currency: string;
  balanceCents: number;
  reservedCents: number;
  availableCents: number;
}

export interface Entry {
  transferId: string | null;
  amountCents: number;
  balanceAfterCents: number;
  createdAt: string;
}

export interface TransferOrder {
  sourceAccountNumber: string;
  destinationAccountNumber: string;
  amountCents: number;
}

export interface Transfer extends TransferOrder {
  id: string;
  currency: string;
  status: TransferStatus;
  reasonCodes: string[];
  requestedAt: string;
  updatedAt: string;
}

export interface TransferStep {
  fromStatus: TransferStatus | null;
  toStatus: TransferStatus;
  reasonCodes: string[];
  occurredAt: string;
}

export interface StuckTransfer {
  id: string;
  status: TransferStatus;
  attempts: number;
  requestedAt: string;
  updatedAt: string;
}

export interface FailedMessage {
  id: string;
  topic: string;
  key: string | null;
  errorType: string;
  receivedAt: string;
  status: 'OPEN' | 'REPLAYED';
  replayable: boolean;
  replayedAt: string | null;
  replayedBy: string | null;
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

const FINAL_STATUSES: TransferStatus[] = ['COMPLETED', 'DECLINED', 'EXPIRED'];

export function isFinal(status: TransferStatus): boolean {
  return FINAL_STATUSES.includes(status);
}
