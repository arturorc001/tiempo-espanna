import { useEffect, useMemo, useState } from 'react';
import { api } from './api';
import type { Forecast, MunicipalityItem, Status } from './types';
import { SpainMap } from './components/SpainMap';
import { MunicipalitySearch } from './components/MunicipalitySearch';
import { Chart } from './charts/Chart';
import {
  PRECIP_COLORS,
  SECTORS,
  SECTOR_COLORS,
  SKY_COLORS,
  fogOption,
  precipitationOption,
  skyOption,
  temperatureOption,
  windOption,
} from './charts/options';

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
  const [province, setProvince] = useState<{ code: string; name: string } | null>(null);
  const [muni, setMuni] = useState<MunicipalityItem | null>(() => {
    const ine = new URLSearchParams(location.search).get('ine');
    return ine ? { ine, name: '', lat: 0, lon: 0, altitude: 0 } : null;
  });
  const [forecast, setForecast] = useState<Forecast | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [days, setDays] = useState(3);

  useEffect(() => {
    api.status().then(setStatus).catch(() => setStatus({ ready: false }));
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
          }
        : null,
    [visible],
  );

  const m = forecast?.municipality;
  const chartHeight = 280;

  return (
    <div className="app">
      <header>
        <h1>Tiempo España</h1>
        <span className="muted">ECMWF IFS 0,25° · datos abiertos</span>
        {status?.ready === false && <span className="badge warn">Datos del modelo aún no disponibles</span>}
        {status?.runTime && <span className="badge">Pasada: {new Date(status.runTime).toLocaleString('es-ES')}</span>}
      </header>

      <div className="layout">
        <aside>
          <SpainMap
            selected={province?.code ?? null}
            onSelect={(code, name) => {
              setProvince({ code, name });
              setMuni(null);
              setForecast(null);
            }}
          />
          {province && (
            <section className="card">
              <h2>{province.name}</h2>
              <MunicipalitySearch province={province.code} onSelect={setMuni} />
            </section>
          )}
        </aside>

        <main>
          {!muni && <div className="card placeholder">Elige una provincia en el mapa y busca un municipio.</div>}
          {loading && <div className="card">Cargando previsión…</div>}
          {error && <div className="card error">{error}</div>}

          {muni && forecast && m && options && (
            <>
              <section className="card">
                <div className="row">
                  <div>
                    <h2>
                      {m.name} <span className="muted">({m.province})</span>
                    </h2>
                    <div className="muted small">
                      Altitud {Math.round(m.altitude)} m · altitud del modelo {Math.round(m.modelAltitude)} m · corrección de temperatura{' '}
                      {m.temperatureAdjustment >= 0 ? '+' : ''}
                      {m.temperatureAdjustment.toFixed(1)} °C · pasada {new Date(forecast.run.runTime).toLocaleString('es-ES')}
                    </div>
                  </div>
                  <div className="days" role="group" aria-label="Días de previsión">
                    {[1, 2, 3, 4, 5, 6, 7].map((n) => (
                      <button key={n} className={n === days ? 'on' : ''} onClick={() => setDays(n)}>
                        {n}
                      </button>
                    ))}
                    <span className="muted small">días</span>
                  </div>
                </div>
                {lowRes && (
                  <div className="banner">
                    ⚠ Los días marcados con ⚠ usan pasos de 6 h (solo pasadas de 00 y 12 UTC) y son más inciertos; los valores horarios se interpolan.
                  </div>
                )}
                {forecast.warnings.map((w) => (
                  <div key={w} className="banner info">
                    {w}
                  </div>
                ))}
              </section>

              <section className="card">
                <h3>Temperatura (°C)</h3>
                <Chart option={options.temp} height={chartHeight} />
              </section>
              <section className="card">
                <h3>Probabilidad de niebla (%)</h3>
                <Chart option={options.fog} height={chartHeight} />
                <div className="muted small">Índice heurístico (no existe visibilidad en los datos abiertos).</div>
              </section>
              <section className="card">
                <h3>Precipitación (mm/h) y total diario</h3>
                <Chart option={options.precip} height={chartHeight} />
                <Legend
                  items={[
                    ['Lluvia', PRECIP_COLORS.rain],
                    ['Nieve', PRECIP_COLORS.snow],
                    ['Aguanieve', PRECIP_COLORS.sleet],
                  ]}
                />
              </section>
              <section className="card">
                <h3>Estado del cielo</h3>
                <Chart option={options.sky} height={chartHeight} />
                <Legend
                  items={[
                    ['Despejado', SKY_COLORS.CLEAR],
                    ['Claros y nubes', SKY_COLORS.PARTLY_CLOUDY],
                    ['Cubierto', SKY_COLORS.OVERCAST],
                  ]}
                />
              </section>
              <section className="card">
                <h3>Viento (km/h) y dirección de procedencia</h3>
                <Chart option={options.wind} height={chartHeight} />
                <Legend items={SECTORS.map((s) => [s, SECTOR_COLORS[s]] as [string, string])} />
                <div className="muted small">Las flechas indican hacia dónde sopla el viento.</div>
              </section>
            </>
          )}
        </main>
      </div>
    </div>
  );
}
