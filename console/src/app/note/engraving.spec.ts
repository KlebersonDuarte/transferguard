import { engrave } from './engraving';

describe('engrave', () => {
  it('draws the same figure for the same transfer', () => {
    expect(engrave('0193f1a2', 6)).toEqual(engrave('0193f1a2', 6));
  });

  it('draws a different figure for every transfer', () => {
    const figures = Array.from({ length: 50 }, (_, i) =>
      JSON.stringify(engrave(`0193f1a2-${i}`, 3)),
    );

    expect(new Set(figures).size).toBe(50);
  });

  it('stays inside the frame', () => {
    const { outer, inner } = engrave('0193f1a2', 6);
    const coordinates = [...outer, ...inner].flatMap((path) => path.match(/-?[\d.]+/g) ?? []);

    expect(Math.max(...coordinates.map((value) => Math.abs(Number(value))))).toBeLessThan(100);
  });
});
