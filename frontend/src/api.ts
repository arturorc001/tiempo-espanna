import type { Forecast, MunicipalityItem, Province, ProvinceOverview, Status, SynopticChart } from './types';

async function get<T>(url: string, signal?: AbortSignal): Promise<T> {
  const res = await fetch(url, { signal });
  if (!res.ok) {
    let msg = `Error ${res.status}`;
    try {
      msg = (await res.json()).error ?? msg;
    } catch {
      /* sin cuerpo JSON */
    }
    throw new Error(msg);
  }
  return res.json() as Promise<T>;
}

export const api = {
  status: () => get<Status>('/api/status'),
  overview: () => get<ProvinceOverview[]>('/api/overview'),
  synoptic: (date: string, signal?: AbortSignal) => get<SynopticChart>(`/api/synoptic?date=${date}`, signal),
  provinces: () => get<Province[]>('/api/provinces'),
  municipalities: (province: string, q: string, signal?: AbortSignal) =>
    get<MunicipalityItem[]>(
      `/api/provinces/${province}/municipalities?limit=30&q=${encodeURIComponent(q)}`,
      signal,
    ),
  forecast: (ine: string, signal?: AbortSignal) =>
    get<Forecast>(`/api/municipalities/${ine}/forecast?days=7`, signal),
};
