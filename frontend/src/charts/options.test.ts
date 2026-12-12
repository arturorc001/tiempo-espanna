import { describe, expect, it } from 'vitest';
import { buildTimeline, dayAreas, dayLabel, baseOption } from './common';
import {
  PRECIP_COLORS,
  SECTOR_COLORS,
  SKY_COLORS,
  fogOption,
  precipitationOption,
  skyOption,
  temperatureOption,
  upperAirOption,
  hasUpperAir,
  windOption,
} from './options';
import { makeDay } from '../test/fixtures';

/* eslint-disable @typescript-eslint/no-explicit-any */
const series = (o: any, i = 0) => (Array.isArray(o.series) ? o.series[i] : o.series);

describe('timeline helpers', () => {
  it('concatenates all hours and records each day range', () => {
    const tl = buildTimeline([makeDay(0), makeDay(1)]);
    expect(tl.hours).toHaveLength(48);
    expect(tl.keys[0]).toBe('2026-12-11T00:00:00+01:00');
    expect(tl.dayRanges[1].first).toBe('2026-12-12T00:00:00+01:00');
    expect(tl.dayRanges[1].last).toBe('2026-12-12T23:00:00+01:00');
  });

  it('formats day labels in Spanish', () => {
    expect(dayLabel('2026-12-11')).toMatch(/vie/i);
    expect(dayLabel('2026-12-11')).toMatch(/dic/i);
  });

  it('marks low-resolution days with a warning sign and appends extra text', () => {
    const tl = buildTimeline([makeDay(0), makeDay(1, { lowResolution: true })]);
    const areas = dayAreas(tl, (d) => `${d.precipTotalMm} mm`);
    expect(areas.data).toHaveLength(2);
    expect(areas.data[0][0].name).not.toContain('⚠');
    expect(areas.data[1][0].name).toContain('⚠');
    expect(areas.data[0][0].name).toContain('0 mm');
  });

  it('thins x labels as more days are shown', () => {
    const interval = (n: number) =>
      (baseOption(buildTimeline(Array.from({ length: n }, (_, i) => makeDay(i))), '') as any).xAxis.axisLabel.interval;
    const key = (h: number) => `2026-12-11T${String(h).padStart(2, '0')}:00:00+01:00`;
    expect(interval(1)(0, key(1))).toBe(true);
    expect(interval(3)(0, key(1))).toBe(false);
    expect(interval(3)(0, key(3))).toBe(true);
    expect(interval(7)(0, key(3))).toBe(false);
    expect(interval(7)(0, key(6))).toBe(true);
  });
});

describe('chart options', () => {
  const days = [makeDay(0, { tempMin: 3.4, tempMax: 14.6, precipTotalMm: 5.25 }), makeDay(1)];

  it('temperature: one point per hour and daily min/max in the day bands', () => {
    const o: any = temperatureOption(days);
    expect(series(o).data).toHaveLength(48);
    expect(series(o).markArea.data[0][0].name).toContain('3° / 15°');
  });

  it('fog: axis capped at 0-100 and one bar per hour', () => {
    const o: any = fogOption([makeDay(0, {}, { fogProbability: 42.4 })]);
    expect(o.yAxis.min).toBe(0);
    expect(o.yAxis.max).toBe(100);
    expect(series(o).data).toEqual(Array(24).fill(42));
  });

  it('precipitation: colour per type and daily total in the band title', () => {
    const d = makeDay(0, { precipTotalMm: 5.25 });
    d.hours[1] = { ...d.hours[1], precipMm: 1, precipType: 'rain' };
    d.hours[2] = { ...d.hours[2], precipMm: 1, precipType: 'snow' };
    d.hours[3] = { ...d.hours[3], precipMm: 1, precipType: 'sleet' };
    const o: any = precipitationOption([d]);
    const data = series(o).data;
    expect(data[1].itemStyle.color).toBe(PRECIP_COLORS.rain);
    expect(data[2].itemStyle.color).toBe(PRECIP_COLORS.snow);
    expect(data[3].itemStyle.color).toBe(PRECIP_COLORS.sleet);
    expect(PRECIP_COLORS.rain).not.toBe(PRECIP_COLORS.snow);
    expect(series(o).markArea.data[0][0].name).toContain('5.3 mm');
  });

  it('precipitation tooltip names the type and shows snow equivalent', () => {
    const d = makeDay(0);
    d.hours[0] = { ...d.hours[0], precipMm: 0.8, snowMm: 0.8, precipType: 'snow' };
    const o: any = precipitationOption([d]);
    const html = o.tooltip.formatter([{ dataIndex: 0 }]);
    expect(html).toContain('Nieve');
    expect(html).toContain('0.80 mm');
  });

  it('sky: bar colour follows the three categories', () => {
    const d = makeDay(0);
    d.hours[0] = { ...d.hours[0], sky: 'CLEAR' };
    d.hours[1] = { ...d.hours[1], sky: 'PARTLY_CLOUDY' };
    d.hours[2] = { ...d.hours[2], sky: 'OVERCAST', cloudCover: 95 };
    const data = series(skyOption([d]) as any).data;
    expect(data.slice(0, 3).map((x: any) => x.itemStyle.color)).toEqual([
      SKY_COLORS.CLEAR,
      SKY_COLORS.PARTLY_CLOUDY,
      SKY_COLORS.OVERCAST,
    ]);
    expect(data[2].value).toBe(95);
  });

  it('wind: bar colour per sector and arrows pointing where the wind blows to', () => {
    const d = makeDay(0);
    d.hours[0] = { ...d.hours[0], windSector: 'N', windDirection: 0 };
    d.hours[1] = { ...d.hours[1], windSector: 'SW', windDirection: 225 };
    const o: any = windOption([d]);
    expect(series(o).data[0].itemStyle.color).toBe(SECTOR_COLORS.N);
    expect(series(o).data[1].itemStyle.color).toBe(SECTOR_COLORS.SW);
    expect(new Set(Object.values(SECTOR_COLORS)).size).toBe(8);
    const arrows = series(o, 1).data;
    expect(arrows[0].symbolRotate).toBe(180);
    expect(arrows[1].symbolRotate).toBe(45);
  });

  it('wind: arrows are thinned when many days are shown', () => {
    const count = (n: number) =>
      series(windOption(Array.from({ length: n }, (_, i) => makeDay(i))) as any, 1).data.filter(
        (x: any) => x.value[1] !== null,
      ).length;
    expect(count(1)).toBe(24);
    expect(count(3)).toBe(36);
    expect(count(5)).toBe(40);
  });
});

describe('upperAirOption', () => {
  it('plots the selected level over every hour', () => {
    const days = [makeDay(0, {}, { t850: 5 }), makeDay(1, {}, { t850: 7 })];
    const s = series(upperAirOption(days, 't850'));
    expect(s.data).toHaveLength(48);
    expect(s.data[0]).toBe(5);
    expect(s.data[47]).toBe(7);
  });

  it('rounds the geopotential anomaly to whole gpm and colours by sign', () => {
    const o: any = upperAirOption([makeDay(0, {}, { z500Anomaly: -42.6 })], 'z500Anomaly');
    expect(series(o).data[0]).toBe(-43);
    expect(o.visualMap.pieces).toHaveLength(2);
  });

  it('detects forecasts without pressure levels', () => {
    expect(hasUpperAir([makeDay(0)])).toBe(true);
    expect(hasUpperAir([makeDay(0, {}, { t850: null })])).toBe(false);
  });
});