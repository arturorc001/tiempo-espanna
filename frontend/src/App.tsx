import { useEffect, useMemo, useState } from 'react';
import { api } from './api';
import type { Forecast, MunicipalityItem, ProvinceOverview, Status } from './types';
import { SpainMap } from './components/SpainMap';
import { SynopticMap } from './components/SynopticMap';
import { MunicipalitySearch } from './components/MunicipalitySearch';
import { DaySummary } from './components/DaySummary';
import { Chart } from './charts/Chart';
import { TEMP_GRADIENT, TEMP_MAX, TEMP_MIN, shortDay } from './lib/weather';
import {
  PRECIP_COLORS,
  SECTORS,
  SECTOR_COLORS,
  SKY_COLORS,
  fogOption,
  precipitationOption,
  skyOption,
  temperatureOption,
  upperAirOption,
  hasUpperAir,
  windOption,
} from './charts/options';

type PageId = 'temp' | 'prov' | 'fronts';

const PAGES: { id: PageId; label: string }[] = [
  { id: 'temp', label: 'Temperaturas' },
  { id: 'prov', label: 'Provincias' },
  { id: 'fronts', label: 'Mapa de frentes' },
];

type TabId = 'temp' | 'fog' | 'precip' | 'sky' | 'wind' | 't850' | 't500' | 'z500';

const TABS: { id: TabId; label: string; title: string }[] = [
  { id: 'temp', label: 'Temperatura', title: 'Temperatura (°C)' },
  { id: 'fog', label: 'Niebla', title: 'Probabilidad de niebla (%)' },
  { id: 'precip', label: 'Lluvia', title: 'Precipitación (mm/h) y total diario' },
  { id: 'sky', label: 'Cielo', title: 'Estado del cielo' },
  { id: 'wind', label: 'Viento', title: 'Viento (km/h) y dirección de procedencia' },
  { id: 't850', label: 'T 850 hPa', title: 'Temperatura a 850 hPa (°C, ~1500 m)' },
  { id: 't500', label: 'T 500 hPa', title: 'Temperatura a 500 hPa (°C, ~5500 m)' },
  { id: 'z500', label: 'Anomalía Z500', title: 'Anomalía de geopotencial a 500 hPa (gpm)' },
];

function Legend({ items }: { items: [string, string][] }) {
  return (
    <div className="legend">
      {items.map(([label, color]) => (
        <span key={label}>
          <i style={{ background: color }} /> {label}
        </span>
      ))}
    </div>
  );
}

export function App() {
  const [status, setStatus] = useState<Status | null>(null);
  const [overview, setOverview] = useState<ProvinceOverview[] | null>(null);
  const [province, setProvince] = useState<{ code: string; name: string } | null>(null);
  const [muni, setMuni] = useState<MunicipalityItem | null>(() => {
    const ine = new URLSearchParams(location.search).get('ine');
    return ine ? { ine, name: '', lat: 0, lon: 0, altitude: 0 } : null;
  });
  const [forecast, setForecast] = useState<Forecast | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [days, setDays] = useState(3);
  const [tab, setTab] = useState<TabId>('temp');
  const [mapDay, setMapDay] = useState(0);
  const [page, setPage] = useState<PageId>('temp');

  const goTo = (p: PageId) => {
    setPage(p);
    setMuni(null);
    setForecast(null);
    setError(null);
  };

  useEffect(() => {
    api.status().then(setStatus).catch(() => setStatus({ ready: false }));
    api.overview().then(setOverview).catch(() => setOverview(null));
  }, []);

  useEffect(() => {
    if (!muni) return;
    const ctrl = new AbortController();
    setLoading(true);
    setError(null);
    api
      .forecast(muni.ine, ctrl.signal)
      .then(setForecast)
      .catch((e: Error) => e.name !== 'AbortError' && setError(e.message))
      .finally(() => setLoading(false));
    return () => ctrl.abort();
  }, [muni]);

  const visible = useMemo(() => forecast?.days.slice(0, days) ?? [], [forecast, days]);
  const upper = hasUpperAir(visible);
  const tabs = TABS.filter((t) => upper || !['t850', 't500', 'z500'].includes(t.id));
  const lowRes = visible.some((d) => d.lowResolution);

  const options = useMemo(
    () =>
      visible.length
        ? {
            temp: temperatureOption(visible),
            fog: fogOption(visible),
            precip: precipitationOption(visible),
            sky: skyOption(visible),
            wind: windOption(visible),
            t850: upperAirOption(visible, 't850'),
            t500: upperAirOption(visible, 't500'),
            z500: upperAirOption(visible, 'z500Anomaly'),
          }
        : null,
    [visible],
  );

  const mapDates = overview?.[0]?.days.map((d) => d.date) ?? [];
  const values = useMemo(() => {
    if (!overview) return undefined;
    const out: Record<string, number> = {};
    for (const p of overview) {
      const d = p.days[mapDay];
      if (d) out[p.code] = d.tempMax;
    }
    return out;
  }, [overview, mapDay]);

  const m = forecast?.municipality;
  const dayChips =
    mapDates.length > 0 ? (
      <div className="chips" role="group" aria-label="Día del mapa">
        {mapDates.map((date, i) => (
          <button key={date} type="button" className={'chip' + (i === mapDay ? ' on' : '')} onClick={() => setMapDay(i)}>
            {i === 0 ? 'Hoy' : shortDay(date).weekday}
          </button>
        ))}
      </div>
    ) : null;
  const activeTab = TABS.find((t) => t.id === tab)!;
  const chartHeight = 380;

  return (
    <div className="app">
      <header className="topbar">
        <div className="brand">
          <span className="logo" aria-hidden>
            ⛅
          </span>
          <div>
            <h1>Tiempo España</h1>
            <span className="muted small">ECMWF IFS 0,25° · datos abiertos</span>
          </div>
        </div>
        <div className="status">
          {status === null ? (
            <span className="badge">Conectando…</span>
          ) : status.ready ? (
            <span className="badge ok">
              <i className="dot" /> Modelo actualizado
              {status.runTime && <> · pasada {new Date(status.runTime).toLocaleString('es-ES', { dateStyle: 'short', timeStyle: 'short' })}</>}
            </span>
          ) : (
            <span className="badge warn">
              <i className="dot" /> Datos del modelo aún no disponibles
            </span>
          )}
        </div>
      </header>

      <nav className="pages" role="tablist" aria-label="Secciones">
        {PAGES.map((p) => (
          <button key={p.id} role="tab" type="button" aria-selected={!muni && p.id === page} className={!muni && p.id === page ? 'on' : ''} onClick={() => goTo(p.id)}>
            {p.label}
          </button>
        ))}
      </nav>

      {!muni && (page === 'temp' || page === 'prov') && (
        <div className="center-col">
          <section className="card map-card">
            <div className="card-head">
              <h2>Máximas por provincia</h2>
              <span className="muted small">capital de provincia</span>
            </div>
            {dayChips}
            <SpainMap
              selected={province?.code ?? null}
              values={values}
              marker={null}
              onSelect={(code, name) => {
                setProvince({ code, name });
                setForecast(null);
                setPage('prov');
              }}
            />
            {values && (
              <div className="scale">
                <div className="scale-bar" style={{ background: TEMP_GRADIENT }} />
                <div className="scale-labels">
                  <span>{TEMP_MIN} °C</span>
                  <span>{Math.round((TEMP_MIN + TEMP_MAX) / 2)} °C</span>
                  <span>{TEMP_MAX} °C</span>
                </div>
              </div>
            )}
          </section>
          {page === 'prov' && !province && (
            <div className="card placeholder">
              <span className="big" aria-hidden>
                🗺️
              </span>
              <p>Selecciona una provincia en el mapa.</p>
            </div>
          )}
          {page === 'prov' && province && (
            <section className="card">
              <h2>{province.name}</h2>
              <MunicipalitySearch province={province.code} onSelect={setMuni} />
            </section>
          )}
        </div>
      )}

      {!muni && page === 'fronts' && (
        <div className="center-col wide">
          <section className="card map-card">
            {dayChips}
            <SynopticMap date={mapDates[mapDay] ?? null} />
          </section>
        </div>
      )}

      {muni && (
        <div className="center-col wide">
          <button type="button" className="back" onClick={() => goTo('prov')}>
            ← Volver a provincias
          </button>
          {loading && (
            <div className="card skeleton" aria-busy="true">
              Cargando previsión…
            </div>
          )}
          {error && <div className="card error">{error}</div>}
          {muni && forecast && m && options && (
            <>
              <section className="card">
                <div className="row">
                  <div>
                    <h2 className="muni-title">
                      {m.name} <span className="muted">({m.province})</span>
                    </h2>
                    <div className="chips-info">
                      <span className="info-chip">⛰ {Math.round(m.altitude)} m</span>
                      <span className="info-chip">Modelo {Math.round(m.modelAltitude)} m</span>
                      <span className="info-chip">
                        Corrección {m.temperatureAdjustment >= 0 ? '+' : ''}
                        {m.temperatureAdjustment.toFixed(1)} °C
                      </span>
                    </div>
                  </div>
                  <div className="segmented" role="group" aria-label="Días de previsión">
                    {[1, 2, 3, 4, 5, 6, 7].map((n) => (
                      <button key={n} type="button" className={n === days ? 'on' : ''} onClick={() => setDays(n)}>
                        {n}
                      </button>
                    ))}
                    <span className="muted small seg-label">días</span>
                  </div>
                </div>
                {lowRes && (
                  <div className="banner">
                    ⚠ Los días marcados con ⚠ usan pasos de 6 h (solo pasadas de 00 y 12 UTC) y son más inciertos; los valores horarios se interpolan.
                  </div>
                )}
              </section>

              <DaySummary days={visible} active={mapDay} onSelect={setMapDay} />

              <section className="card">
                <div className="tabs" role="tablist" aria-label="Gráficos">
                  {tabs.map((t) => (
                    <button
                      key={t.id}
                      role="tab"
                      type="button"
                      aria-selected={t.id === tab}
                      className={t.id === tab ? 'on' : ''}
                      onClick={() => setTab(t.id)}
                    >
                      {t.label}
                    </button>
                  ))}
                </div>
                <h3>{activeTab.title}</h3>
                <div className="chart-scroll">
                  <div style={{ minWidth: Math.max(560, days * 130) }}>
                    <Chart option={options[tab]} height={chartHeight} />
                  </div>
                </div>
                {tab === 'z500' && (
                  <div className="muted small">Anomalía aproximada respecto a una climatología simplificada (latitud y época del año): ECMWF Open Data no incluye climatología. Rojo = más alto de lo normal (dorsal/aire cálido), azul = más bajo (vaguada/aire frío).</div>
                )}
                {tab === 'fog' && <div className="muted small">Índice heurístico (no existe visibilidad en los datos abiertos).</div>}
                {tab === 'precip' && (
                  <Legend
                    items={[
                      ['Lluvia', PRECIP_COLORS.rain],
                      ['Nieve', PRECIP_COLORS.snow],
                      ['Aguanieve', PRECIP_COLORS.sleet],
                    ]}
                  />
                )}
                {tab === 'sky' && (
                  <Legend
                    items={[
                      ['Despejado', SKY_COLORS.CLEAR],
                      ['Claros y nubes', SKY_COLORS.PARTLY_CLOUDY],
                      ['Cubierto', SKY_COLORS.OVERCAST],
                    ]}
                  />
                )}
                {tab === 'wind' && (
                  <>
                    <Legend items={SECTORS.map((s) => [s, SECTOR_COLORS[s]] as [string, string])} />
                    <div className="muted small">Las flechas indican hacia dónde sopla el viento.</div>
                  </>
                )}
              </section>
            </>
          )}
        </div>
      )}
    </div>
  );
}
