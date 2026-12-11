import type { Day } from '../types';

const STOPS: [number, string][] = [
  [-5, '#6366f1'],
  [0, '#38bdf8'],
  [8, '#34d399'],
  [15, '#fde047'],
  [22, '#fb923c'],
  [30, '#ef4444'],
  [38, '#991b1b'],
];

export const TEMP_MIN = STOPS[0][0];
export const TEMP_MAX = STOPS[STOPS.length - 1][0];
export const TEMP_GRADIENT = `linear-gradient(90deg, ${STOPS.map(
  ([t, c]) => `${c} ${((t - TEMP_MIN) / (TEMP_MAX - TEMP_MIN)) * 100}%`,
).join(', ')})`;

const hex = (c: string) => [1, 3, 5].map((i) => parseInt(c.slice(i, i + 2), 16));

/** Color de la escala continua de temperatura (°C). */
export function tempColor(t: number): string {
  if (t <= STOPS[0][0]) return STOPS[0][1];
  if (t >= STOPS[STOPS.length - 1][0]) return STOPS[STOPS.length - 1][1];
  const i = STOPS.findIndex(([v]) => v > t);
  const [t0, c0] = STOPS[i - 1];
  const [t1, c1] = STOPS[i];
  const f = (t - t0) / (t1 - t0);
  const a = hex(c0);
  const b = hex(c1);
  return `rgb(${a.map((v, k) => Math.round(v + f * (b[k] - v))).join(',')})`;
}

export interface DayIcon {
  icon: string;
  label: string;
}

export function dayIcon(d: Day): DayIcon {
  if (d.precipTotalMm >= 0.5) {
    const snow = d.snowTotalMm / d.precipTotalMm;
    if (snow >= 0.6) return { icon: '❄️', label: 'Nieve' };
    if (snow > 0.3) return { icon: '🌨️', label: 'Aguanieve' };
    return d.precipTotalMm >= 5 ? { icon: '🌧️', label: 'Lluvia' } : { icon: '🌦️', label: 'Lluvia débil' };
  }
  const day = d.hours.filter((h) => h.hour >= 7 && h.hour <= 20);
  const hs = day.length ? day : d.hours;
  const cloud = hs.reduce((s, h) => s + h.cloudCover, 0) / Math.max(1, hs.length);
  if (cloud < 25) return { icon: '☀️', label: 'Despejado' };
  if (cloud < 70) return { icon: '⛅', label: 'Nubes y claros' };
  return { icon: '☁️', label: 'Cubierto' };
}

export function maxWind(d: Day): { kmh: number; sector: string } {
  let best = { kmh: 0, sector: '–' };
  for (const h of d.hours) {
    if (h.windSpeedKmh >= best.kmh) best = { kmh: h.windSpeedKmh, sector: h.windSector };
  }
  return best;
}

export function shortDay(iso: string): { weekday: string; date: string } {
  const dt = new Date(iso + 'T12:00:00');
  return {
    weekday: dt.toLocaleDateString('es-ES', { weekday: 'short' }).replace('.', ''),
    date: dt.toLocaleDateString('es-ES', { day: 'numeric', month: 'short' }).replace('.', ''),
  };
}
