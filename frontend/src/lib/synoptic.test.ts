import { describe, expect, it } from 'vitest';
import { frontMarks, isobarLevels, leftNormal, markPath, pickLabels, type XY } from './synoptic';

describe('synoptic helpers', () => {
  it('leftNormal apunta hacia arriba cuando se viaja hacia el este', () => {
    expect(leftNormal(1, 0)).toEqual([0, -1]);
  });

  it('isobarLevels da múltiplos de 4 dentro del rango', () => {
    expect(isobarLevels(1001.2, 1013, 4)).toEqual([1004, 1008, 1012]);
  });

  it('frontMarks reparte símbolos a intervalos regulares', () => {
    const line: XY[] = [
      [0, 0],
      [200, 0],
    ];
    const marks = frontMarks(line, 'cold', 40);
    expect(marks.length).toBeGreaterThanOrEqual(4);
    expect(marks.every((m) => m.kind === 'triangle')).toBe(true);
    expect(marks[1].x - marks[0].x).toBeCloseTo(40);
  });

  it('el frente cálido usa semicírculos y el estacionario alterna ambos lados', () => {
    const line: XY[] = [
      [0, 0],
      [300, 0],
    ];
    expect(frontMarks(line, 'warm').every((m) => m.kind === 'semicircle')).toBe(true);
    const st = frontMarks(line, 'stationary');
    expect(new Set(st.map((m) => m.kind))).toEqual(new Set(['triangle', 'semicircle']));
    expect(st.find((m) => m.kind === 'semicircle')?.side).toBe(-1);
  });

  it('el triángulo del frío queda a la izquierda del recorrido (hacia arriba en pantalla)', () => {
    const [m] = frontMarks(
      [
        [0, 0],
        [100, 0],
      ],
      'cold',
    );
    expect(markPath(m)).toMatch(/^M.*Z$/);
    const ys = [...markPath(m).matchAll(/,(-?[\d.]+)/g)].map((x) => Number(x[1]));
    expect(Math.min(...ys)).toBeLessThan(0);
  });

  it('pickLabels respeta la distancia mínima y el recuadro', () => {
    const pts: XY[] = Array.from({ length: 60 }, (_, i) => [100 + i * 3, 100]);
    const labels = pickLabels(
      [
        { level: 1000, pts },
        { level: 1004, pts: pts.map(([x, y]) => [x, y + 10] as XY) },
      ],
      { w: 760, h: 520, margin: 18 },
      90,
    );
    expect(labels).toHaveLength(1);
  });
});
