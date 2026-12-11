import type { EChartsOption } from 'echarts';
import type { Day, Hour } from '../types';

export interface Timeline {
  hours: Hour[];
  keys: string[];
  dayRanges: { day: Day; first: string; last: string }[];
}

export function buildTimeline(days: Day[]): Timeline {
  const hours = days.flatMap((d) => d.hours);
  const keys = hours.map((h) => h.time);
  const dayRanges = days.map((d) => ({ day: d, first: d.hours[0].time, last: d.hours[d.hours.length - 1].time }));
  return { hours, keys, dayRanges };
}

export function dayLabel(iso: string): string {
  return new Date(iso + 'T12:00:00').toLocaleDateString('es-ES', {
    weekday: 'short',
    day: 'numeric',
    month: 'short',
  });
}

/** Franjas alternas por día con su título (y un texto adicional opcional, p. ej. el total de lluvia). */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function dayAreas(tl: Timeline, extra?: (d: Day) => string): any {
  return {
    silent: true,
    data: tl.dayRanges.map(({ day, first, last }, i) => [
      {
        xAxis: first,
        name: dayLabel(day.date) + (day.lowResolution ? ' ⚠' : '') + (extra ? ` · ${extra(day)}` : ''),
        itemStyle: { color: i % 2 === 0 ? 'rgba(148,163,184,0.10)' : 'rgba(148,163,184,0.02)' },
        label: { show: true, position: 'insideTop', color: '#334155', fontSize: 11, fontWeight: 600 },
      },
      { xAxis: last },
    ]),
  };
}

export function baseOption(tl: Timeline, unit: string): EChartsOption {
  const every = tl.dayRanges.length <= 2 ? 1 : tl.dayRanges.length <= 4 ? 3 : 6;
  return {
    animation: false,
    grid: { left: 52, right: 16, top: 34, bottom: 28 },
    tooltip: { trigger: 'axis', axisPointer: { type: 'line' } },
    xAxis: {
      type: 'category',
      data: tl.keys,
      boundaryGap: true,
      axisLabel: {
        formatter: (v: string) => `${v.slice(11, 13)}h`,
        interval: (_i: number, v: string) => Number(v.slice(11, 13)) % every === 0,
        color: '#64748b',
      },
      axisTick: { alignWithLabel: true },
    },
    yAxis: { type: 'value', name: unit, nameTextStyle: { color: '#64748b' }, axisLabel: { color: '#64748b' } },
  };
}

export function tooltipTitle(h: Hour): string {
  return `${dayLabel(h.time.slice(0, 10))} ${String(h.hour).padStart(2, '0')}:00`;
}
