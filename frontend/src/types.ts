export interface Province {
  code: string;
  name: string;
}

export interface MunicipalityItem {
  ine: string;
  name: string;
  lat: number;
  lon: number;
  altitude: number;
}

export type PrecipType = 'none' | 'rain' | 'snow' | 'sleet';
export type Sky = 'CLEAR' | 'PARTLY_CLOUDY' | 'OVERCAST';

export interface Hour {
  time: string;
  hour: number;
  stepResolutionHours: number;
  temperature: number;
  fogProbability: number;
  precipMm: number;
  snowMm: number;
  snowFraction: number;
  precipType: PrecipType;
  cloudCover: number;
  sky: Sky;
  skyLabel: string;
  windSpeedKmh: number;
  windDirection: number;
  windSector: string;
  t850: number | null;
  t500: number | null;
  z500: number | null;
  z500Anomaly: number | null;
}

export interface Day {
  date: string;
  lowResolution: boolean;
  tempMin: number;
  tempMax: number;
  precipTotalMm: number;
  snowTotalMm: number;
  hours: Hour[];
}

export interface Forecast {
  municipality: {
    ine: string;
    name: string;
    province: string;
    timeZone: string;
    lat: number;
    lon: number;
    altitude: number;
    modelAltitude: number;
    temperatureAdjustment: number;
  };
  run: { runTime: string; maxStepHours: number; hourlyStepLimit: number };
  warnings: string[];
  days: Day[];
}

export interface Status {
  ready: boolean;
  runTime?: string;
}

export interface OverviewDay {
  date: string;
  tempMin: number;
  tempMax: number;
  precipTotalMm: number;
}

export interface ProvinceOverview {
  code: string;
  name: string;
  municipality: string;
  days: OverviewDay[];
}

export interface PressureCenter {
  type: 'A' | 'B';
  lat: number;
  lon: number;
  hPa: number;
}

export interface FrontLine {
  type: 'cold' | 'warm' | 'stationary';
  /** [lon, lat]; el lado hacia el que avanza queda a la izquierda del recorrido. */
  points: [number, number][];
}

export interface SynopticChart {
  runTime: string;
  validTime: string;
  north: number;
  west: number;
  step: number;
  ni: number;
  nj: number;
  msl: number[];
  centers: PressureCenter[];
  fronts: FrontLine[];
}
