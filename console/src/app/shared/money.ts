import { Pipe, PipeTransform } from '@angular/core';

const FORMAT = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'BRL' });
const TYPED_AMOUNT = /^(\d{1,12})(?:[.,](\d{1,2}))?$/;

export function formatCents(cents: number): string {
  return FORMAT.format(cents / 100);
}

export function parseCents(typed: string): number | null {
  const match = TYPED_AMOUNT.exec(typed.trim());
  if (!match) {
    return null;
  }
  const cents = Number(match[1]) * 100 + Number((match[2] ?? '').padEnd(2, '0'));
  return cents > 0 ? cents : null;
}

@Pipe({ name: 'money' })
export class MoneyPipe implements PipeTransform {
  transform(cents: number): string {
    return formatCents(cents);
  }
}
