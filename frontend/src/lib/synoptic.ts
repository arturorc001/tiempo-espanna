export type XY = [number, number];

export interface FrontMark {
  x: number;
  y: number;
  /** Tangente unitaria del recorrido. */
  tx: number;
  ty: number;
  kind: 'triangle' | 'semicircle';
  /** +1 = lado izquierdo del recorrido, -1 = derecho. */
  side: 1 | -1;
}

/** Normal a la izquierda del recorrido en coordenadas de pantalla (y hacia abajo). */
export function leftNormal(tx: number, ty: number): XY {
  return [ty, -tx];
}

/** Reparte símbolos a lo largo de una polilínea de pantalla cada `spacing` px. */
export function frontMarks(
  line: XY[],
  type: 'cold' | 'warm' | 'stationary',
  spacing = 34,
): FrontMark[] {
  const marks: FrontMark[] = [];
  let carried = spacing / 2;
  let n = 0;
  for (let i = 1; i < line.length; i++) {
    const [x0, y0] = line[i - 1];
    const [x1, y1] = line[i];
    const len = Math.hypot(x1 - x0, y1 - y0);
    if (len === 0) continue;
    const tx = (x1 - x0) / len;
    const ty = (y1 - y0) / len;
    let d = carried;
    while (d <= len) {
      const kind = type === 'cold' ? 'triangle' : type === 'warm' ? 'semicircle' : n % 2 === 0 ? 'triangle' : 'semicircle';
      const side = type === 'stationary' && kind === 'semicircle' ? -1 : 1;
      marks.push({ x: x0 + tx * d, y: y0 + ty * d, tx, ty, kind, side });
      n++;
      d += spacing;
    }
    carried = d - len;
  }
  return marks;
}

/** Trazado SVG del símbolo (triángulo de base 16 px y altura 13 px, o semicírculo de radio 8 px). */
export function markPath(m: FrontMark): string {
  const [nx0, ny0] = leftNormal(m.tx, m.ty);
  const nx = nx0 * m.side;
  const ny = ny0 * m.side;
  const f = (n: number) => n.toFixed(1);
  if (m.kind === 'triangle') {
    const a = [m.x - m.tx * 8, m.y - m.ty * 8];
    const b = [m.x + m.tx * 8, m.y + m.ty * 8];
    const c = [m.x + nx * 13, m.y + ny * 13];
    return `M${f(a[0])},${f(a[1])}L${f(b[0])},${f(b[1])}L${f(c[0])},${f(c[1])}Z`;
  }
  const r = 8;
  const pts: string[] = [];
  for (let k = 0; k <= 10; k++) {
    const th = Math.PI - (Math.PI * k) / 10;
    const px = m.x + m.tx * r * Math.cos(th) + nx * r * Math.sin(th);
    const py = m.y + m.ty * r * Math.cos(th) + ny * r * Math.sin(th);
    pts.push(`${k === 0 ? 'M' : 'L'}${f(px)},${f(py)}`);
  }
  return pts.join('') + 'Z';
}

export function linePath(line: XY[]): string {
  return line.map((p, i) => `${i === 0 ? 'M' : 'L'}${p[0].toFixed(1)},${p[1].toFixed(1)}`).join('');
}

/** Niveles de isobara cada `step` hPa que cubren el rango de datos. */
export function isobarLevels(min: number, max: number, step = 4): number[] {
  const out: number[] = [];
  for (let v = Math.ceil(min / step) * step; v <= max; v += step) out.push(v);
  return out;
}

/** Elige posiciones para etiquetas dentro del recuadro, separadas al menos `gap` px. */
export function pickLabels(
  rings: { level: number; pts: XY[] }[],
  box: { w: number; h: number; margin: number },
  gap = 110,
): { x: number; y: number; level: number; angle: number }[] {
  const out: { x: number; y: number; level: number; angle: number }[] = [];
  const inside = (p: XY) =>
    p[0] > box.margin && p[0] < box.w - box.margin && p[1] > box.margin && p[1] < box.h - box.margin;
  for (const ring of rings) {
    if (ring.pts.length < 25) continue;
    const mid = Math.floor(ring.pts.length / 2);
    for (let k = 0; k < ring.pts.length; k += 1) {
      const i = (mid + k) % ring.pts.length;
      const p = ring.pts[i];
      if (!inside(p) || i < 2 || i > ring.pts.length - 3) continue;
      if (out.some((o) => Math.hypot(o.x - p[0], o.y - p[1]) < gap)) continue;
      const a = ring.pts[i - 2];
      const b = ring.pts[i + 2];
      let angle = (Math.atan2(b[1] - a[1], b[0] - a[0]) * 180) / Math.PI;
      if (angle > 90) angle -= 180;
      if (angle < -90) angle += 180;
      out.push({ x: p[0], y: p[1], level: ring.level, angle });
      break;
    }
  }
  return out;
}
