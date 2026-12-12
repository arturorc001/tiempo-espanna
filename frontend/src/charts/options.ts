import type { EChartsOption } from 'echarts';
import type { Day, PrecipType, Sky } from '../types';
import { baseOption, buildTimeline, dayAreas, tooltipTitle } from './common';

export const SECTOR_COLORS: Record<string, string> = {
  N: '#2563eb',
  NE: '#06b6d4',
  E: '#16a34a',
  SE: '#a3e635',
  S: '#f59e0b',
  SW: '#ef4444',
  W: '#a855f7',
  NW: '#ec4899',
};
export const SECTORS = Object.keys(SECTOR_COLORS);

export const PRECIP_COLORS: Record<PrecipType, string> = {
  none: '#94a3b8',
  rain: '#2563eb',
  snow: '#67e8f9',
  sleet: '#a855f7',
};
export const SKY_COLORS: Record<Sky, string> = {
  CLEAR: '#facc15',
  PARTLY_CLOUDY: '#94a3b8',
  OVERCAST: '#475569',
};

export function temperatureOption(days: Day[]): EChartsOption {
  const tl = buildTimeline(days);
  const base = baseOption(tl, '°C');
  return {
    ...base,
    tooltip: {
      trigger: 'axis',
      formatter: (p: any) => {
        const h = tl.hours[p[0].dataIndex];
        return `${tooltipTitle(h)}<br/><b>${h.temperature.toFixed(1)} °C</b>`;
      },
    },
    series: [
      {
        type: 'line',
        smooth: true,
        showSymbol: false,
        data: tl.hours.map((h) => Number(h.temperature.toFixed(1))),
        lineStyle: { color: '#ef4444', width: 2 },
        areaStyle: { color: 'rgba(239,68,68,0.15)' },
        markArea: dayAreas(tl, (d) => `${Math.round(d.tempMin)}° / ${Math.round(d.tempMax)}°`),
        markLine: { silent: true, symbol: 'none', data: [{ yAxis: 0 }], lineStyle: { color: '#0ea5e9', type: 'dashed' }, label: { show: false } },
      },
    ],
  };
}

export function fogOption(days: Day[]): EChartsOption {
  const tl = buildTimeline(days);
  const base = baseOption(tl, '%');
  return {
    ...base,
    yAxis: { ...(base.yAxis as object), min: 0, max: 100 },
    tooltip: {
      trigger: 'axis',
      formatter: (p: any) => {
        const h = tl.hours[p[0].dataIndex];
        return `${tooltipTitle(h)}<br/>Probabilidad de niebla: <b>${Math.round(h.fogProbability)} %</b>`;
      },
    },
    visualMap: {
      show: false,
      dimension: 1,
      pieces: [
        { lt: 20, color: '#cbd5e1' },
        { gte: 20, lt: 40, color: '#94a3b8' },
        { gte: 40, lt: 60, color: '#64748b' },
        { gte: 60, lt: 80, color: '#475569' },
        { gte: 80, color: '#1e293b' },
      ],
    },
    series: [
      {
        type: 'bar',
        barCategoryGap: '10%',
        data: tl.hours.map((h) => Math.round(h.fogProbability)),
        markArea: dayAreas(tl),
      },
    ],
  };
}

export function precipitationOption(days: Day[]): EChartsOption {
  const tl = buildTimeline(days);
  const base = baseOption(tl, 'mm/h');
  return {
    ...base,
    tooltip: {
      trigger: 'axis',
      formatter: (p: any) => {
        const h = tl.hours[p[0].dataIndex];
        const t = { none: 'Sin precipitación', rain: 'Lluvia', snow: 'Nieve', sleet: 'Aguanieve' }[h.precipType];
        return `${tooltipTitle(h)}<br/>${t}: <b>${h.precipMm.toFixed(2)} mm</b>` +
          (h.snowMm > 0 ? `<br/>Equivalente en nieve: ${h.snowMm.toFixed(2)} mm` : '');
      },
    },
    series: [
      {
        type: 'bar',
        barCategoryGap: '10%',
        data: tl.hours.map((h) => ({
          value: Number(h.precipMm.toFixed(2)),
          itemStyle: { color: PRECIP_COLORS[h.precipType] },
        })),
        markArea: dayAreas(tl, (d) => `${d.precipTotalMm.toFixed(1)} mm`),
      },
    ],
  };
}

export function skyOption(days: Day[]): EChartsOption {
  const tl = buildTimeline(days);
  const base = baseOption(tl, '% nubosidad');
  return {
    ...base,
    yAxis: { ...(base.yAxis as object), min: 0, max: 100 },
    tooltip: {
      trigger: 'axis',
      formatter: (p: any) => {
        const h = tl.hours[p[0].dataIndex];
        return `${tooltipTitle(h)}<br/>${h.skyLabel}: <b>${Math.round(h.cloudCover)} %</b>`;
      },
    },
    series: [
      {
        type: 'bar',
        barCategoryGap: '10%',
        data: tl.hours.map((h) => ({
          value: Math.round(h.cloudCover),
          itemStyle: { color: SKY_COLORS[h.sky] },
        })),
        markArea: dayAreas(tl),
      },
    ],
  };
}

export function windOption(days: Day[]): EChartsOption {
  const tl = buildTimeline(days);
  const base = baseOption(tl, 'km/h');
  const step = tl.hours.length > 96 ? 3 : tl.hours.length > 48 ? 2 : 1;
  const maxSpeed = Math.max(10, ...tl.hours.map((h) => h.windSpeedKmh));
  return {
    ...base,
    tooltip: {
      trigger: 'axis',
      formatter: (p: any) => {
        const h = tl.hours[p[0].dataIndex];
        return `${tooltipTitle(h)}<br/><b>${h.windSpeedKmh.toFixed(0)} km/h</b> del ${h.windSector} (${Math.round(h.windDirection)}°)`;
      },
    },
    series: [
      {
        type: 'bar',
        barCategoryGap: '10%',
        data: tl.hours.map((h) => ({
          value: Number(h.windSpeedKmh.toFixed(1)),
          itemStyle: { color: SECTOR_COLORS[h.windSector] ?? '#64748b' },
        })),
        markArea: dayAreas(tl),
      },
      {
        // Flechas que apuntan hacia donde sopla el viento (dirección de origen + 180°).
        type: 'scatter',
        silent: true,
        symbol: 'path://M0,-10 L5,4 L0,1 L-5,4 Z',
        symbolSize: 14,
        z: 5,
        data: tl.hours.map((h, i) =>
          i % step === 0
            ? {
                value: [h.time, maxSpeed * 1.08],
                symbolRotate: (h.windDirection + 180) % 360,
                itemStyle: { color: SECTOR_COLORS[h.windSector] ?? '#64748b' },
              }
            : { value: [h.time, null] },
        ),
      },
    ],
  };
}

export type UpperKey = 't850' | 't500' | 'z500Anomaly';

export function hasUpperAir(days: Day[]): boolean {
  return days.length > 0 && days[0].hours.length > 0 && days[0].hours[0].t850 != null;
}

/** Serie continua de un nivel de presión; la anomalía usa colores según signo. */
export function upperAirOption(days: Day[], key: UpperKey): EChartsOption {
  const tl = buildTimeline(days);
  const anomaly = key === 'z500Anomaly';
  const unit = anomaly ? 'gpm' : '°C';
  const base = baseOption(tl, unit);
  const val = (i: number) => {
    const v = tl.hours[i][key];
    return v == null ? null : Number(v.toFixed(anomaly ? 0 : 1));
  };
  const data = tl.hours.map((_, i) => val(i));
  const color = anomaly ? '#8b5cf6' : key === 't850' ? '#f97316' : '#0ea5e9';
  return {
    ...base,
    tooltip: {
      trigger: 'axis',
      formatter: (p: any) => {
        const h = tl.hours[p[0].dataIndex];
        const v = h[key];
        const extra = anomaly && h.z500 != null ? `<br/>Z500: ${Math.round(h.z500)} gpm` : '';
        return `${tooltipTitle(h)}<br/><b>${v == null ? '—' : `${anomaly && v > 0 ? '+' : ''}${v.toFixed(anomaly ? 0 : 1)} ${unit}`}</b>${extra}`;
      },
    },
    visualMap: anomaly
      ? {
          show: false,
          dimension: 1,
          pieces: [
            { lte: -1, color: '#2563eb' },
            { gt: -1, color: '#ef4444' },
          ],
        }
      : undefined,
    series: [
      {
        type: 'line',
        smooth: true,
        showSymbol: false,
        data,
        lineStyle: { color: anomaly ? undefined : color, width: 2 },
        areaStyle: { color: anomaly ? undefined : `${color}26`, opacity: anomaly ? 0.2 : 1 },
        markLine: { silent: true, symbol: 'none', data: [{ yAxis: 0 }], lineStyle: { color: '#64748b', type: 'dashed' }, label: { show: false } },
      },
    ],
  };
}
