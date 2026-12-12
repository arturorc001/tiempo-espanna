import type { Day, Forecast, Hour, PrecipType, Sky } from '../types';

export function hour(day: number, h: number, over: Partial<Hour> = {}): Hour {
  const date = `2026-12-${String(11 + day).padStart(2, '0')}`;
  return {
    time: `${date}T${String(h).padStart(2, '0')}:00:00+01:00`,
    hour: h,
    stepResolutionHours: 3,
    temperature: 10,
    fogProbability: 0,
    precipMm: 0,
    snowMm: 0,
    snowFraction: 0,
    precipType: 'none' as PrecipType,
    cloudCover: 10,
    sky: 'CLEAR' as Sky,
    skyLabel: 'Despejado',
    windSpeedKmh: 10,
    windDirection: 0,
    windSector: 'N',
    t850: 8,
    t500: -20,
    z500: 5600,
    z500Anomaly: 20,
    ...over,
  };
}

export function makeDay(index: number, over: Partial<Day> = {}, hourOver: Partial<Hour> = {}): Day {
  return {
    date: `2026-12-${String(11 + index).padStart(2, '0')}`,
    lowResolution: false,
    tempMin: 4,
    tempMax: 15,
    precipTotalMm: 0,
    snowTotalMm: 0,
    hours: Array.from({ length: 24 }, (_, h) => hour(index, h, hourOver)),
    ...over,
  };
}

export function makeForecast(nDays = 7): Forecast {
  return {
    municipality: {
      ine: '18087',
      name: 'Granada',
      province: 'Granada',
      timeZone: 'Europe/Madrid',
      lat: 37.17,
      lon: -3.6,
      altitude: 693,
      modelAltitude: 1046,
      temperatureAdjustment: 2.3,
    },
    run: { runTime: '2026-12-11T00:00:00Z', maxStepHours: 192, hourlyStepLimit: 144 },
    warnings: ['aviso del servidor'],
    days: Array.from({ length: nDays }, (_, i) => makeDay(i, { lowResolution: i >= 5 })),
  };
}
