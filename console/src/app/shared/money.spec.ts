import { formatCents, parseCents } from './money';

describe('money', () => {
  it.each([
    ['150', 15_000],
    ['150.5', 15_050],
    ['0,29', 29],
    [' 1500.00 ', 150_000],
    ['999999999999.99', 99_999_999_999_999],
  ])('reads %s as cents', (typed, cents) => {
    expect(parseCents(typed)).toBe(cents);
  });

  it.each(['', '0', '0.00', '-5', '1,500', '1.500,00', '1e3', 'ten', '1.234'])(
    'refuses %j',
    (typed) => {
      expect(parseCents(typed)).toBeNull();
    },
  );

  it('shows cents as reais', () => {
    expect(formatCents(-123_456)).toBe('-R$1,234.56');
  });
});
