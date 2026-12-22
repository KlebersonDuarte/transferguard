export interface Engraving {
  outer: string[];
  inner: string[];
}

const POINTS = 200;

export function engrave(seed: string, lines: number): Engraving {
  const random = generator(seed);
  const petals = 4 + Math.floor(random() * 9);
  const innerPetals = 4 + Math.floor(random() * 6);
  const ripple = 2 + Math.floor(random() * 3);
  const depth = 10 + random() * 11;
  const lace = 2 + random() * 5;
  const innerDepth = 10 + random() * 8;

  return {
    outer: family(
      lines,
      (angle, phase) =>
        72 +
        depth * Math.sin(petals * angle + phase) +
        lace * Math.cos(petals * ripple * angle - phase),
    ),
    inner: family(
      lines,
      (angle, phase) =>
        32 +
        innerDepth * Math.sin(innerPetals * angle + phase) +
        5 * Math.cos(innerPetals * ripple * angle - phase),
    ),
  };
}

function family(lines: number, radius: (angle: number, phase: number) => number): string[] {
  return Array.from({ length: lines }, (_, line) => {
    const phase = (line * 2 * Math.PI) / lines;
    const points = Array.from({ length: POINTS }, (_, point) => {
      const angle = (point * 2 * Math.PI) / POINTS;
      const distance = radius(angle, phase);
      return `${(distance * Math.cos(angle)).toFixed(1)} ${(distance * Math.sin(angle)).toFixed(1)}`;
    });
    return `M${points.join('L')}Z`;
  });
}

function generator(seed: string): () => number {
  let state = 2_166_136_261;
  for (const character of seed) {
    state = Math.imul(state ^ character.charCodeAt(0), 16_777_619);
  }
  return () => {
    state = Math.imul(state ^ (state >>> 15), 2_246_822_519) + 1_640_531_527;
    return ((state ^ (state >>> 13)) >>> 0) / 4_294_967_296;
  };
}
