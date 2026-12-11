import { describe, expect, it } from 'vitest';
import { dayIcon, maxWind, tempColor } from './weather';
import { makeDay } from '../test/fixtures';

describe('weather helpers', () => {
  it('tempColor clamps and interpolates', () => {
    expect(tempColor(-50)).toBe('#6366f1');
    expect(tempColor(99)).toBe('#991b1b');
    expect(tempColor(20)).toMatch(/^rgb\(/);
    expect(tempColor(10)).not.toBe(tempColor(30));
  });

  it('dayIcon prefers precipitation over clouds', () => {
    const d = makeDay(0);
    expect(dayIcon({ ...d, precipTotalMm: 12, snowTotalMm: 0 }).icon).toBe('🌧️');
    expect(dayIcon({ ...d, precipTotalMm: 3, snowTotalMm: 0 }).icon).toBe('🌦️');
    expect(dayIcon({ ...d, precipTotalMm: 4, snowTotalMm: 4 }).icon).toBe('❄️');
  });

  it('dayIcon uses mean cloud cover when dry', () => {
    const d = makeDay(0);
    const withCloud = (c: number) => ({
      ...d,
      precipTotalMm: 0,
      snowTotalMm: 0,
      hours: d.hours.map((h) => ({ ...h, cloudCover: c })),
    });
    expect(dayIcon(withCloud(5)).icon).toBe('☀️');
    expect(dayIcon(withCloud(50)).icon).toBe('⛅');
    expect(dayIcon(withCloud(95)).icon).toBe('☁️');
  });

  it('maxWind returns the strongest hour', () => {
    const d = makeDay(0);
    const hours = d.hours.map((h, i) => ({ ...h, windSpeedKmh: i === 5 ? 80 : 10, windSector: i === 5 ? 'NO' : 'N' }));
    expect(maxWind({ ...d, hours })).toEqual({ kmh: 80, sector: 'NO' });
  });
});
