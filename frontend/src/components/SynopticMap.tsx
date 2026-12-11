import { useEffect, useMemo, useState } from 'react';
import { geoConicConformal, geoGraticule10, geoPath } from 'd3-geo';
import { contours } from 'd3-contour';
import { feature } from 'topojson-client';
import type { FeatureCollection, Geometry } from 'geojson';
import type { Topology } from 'topojson-specification';

import { api } from '../api';
import type { SynopticChart } from '../types';
import { type XY, frontMarks, isobarLevels, linePath, markPath, pickLabels } from '../lib/synoptic';

const W = 760;
const H = 520;
const COLD = '#1d4ed8';
const WARM = '#dc2626';

function fmtDate(iso: string) {
  const [y, m, d] = iso.slice(0, 10).split('-');
  return `${d}/${m}/${y}`;
}

export function SynopticMap({ date }: { date: string | null }) {
  const [chart, setChart] = useState<SynopticChart | null>(null);
  const [land, setLand] = useState<FeatureCollection<Geometry> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    fetch('/data/land-50m.json')
      .then((r) => r.json())
      .then((topo: Topology) => setLand(feature(topo, topo.objects.land) as unknown as FeatureCollection<Geometry>))
      .catch(() => setLand(null));
  }, []);

  useEffect(() => {
    if (!date) return;
    const ctl = new AbortController();
    setLoading(true);
    setError(null);
    api
      .synoptic(date, ctl.signal)
      .then((c) => setChart(c))
      .catch((e: Error) => {
        if (ctl.signal.aborted) return;
        setChart(null);
        setError(e.message);
      })
      .finally(() => {
        if (!ctl.signal.aborted) setLoading(false);
      });
    return () => ctl.abort();
  }, [date]);

  const view = useMemo(() => {
    const projection = geoConicConformal().rotate([10, 0]).parallels([35, 62]).center([0, 48]);
    projection.fitExtent(
      [
        [4, 4],
        [W - 4, H - 4],
      ],
      {
        type: 'MultiPoint',
        coordinates: [
          [-48, 62],
          [34, 62],
          [-48, 32],
          [34, 32],
          [-12, 66],
          [-12, 28],
        ],
      },
    );
    return { projection, path: geoPath(projection) };
  }, []);

  const drawn = useMemo(() => {
    if (!chart) return null;
    const { projection } = view;
    const toXY = (lon: number, lat: number) => projection([lon, lat]) as XY;
    const levels = isobarLevels(Math.min(...chart.msl), Math.max(...chart.msl));
    const gen = contours().size([chart.ni, chart.nj]).thresholds(levels);
    const rings: { level: number; pts: XY[] }[] = [];
    for (const c of gen(chart.msl)) {
      for (const poly of c.coordinates) {
        for (const ring of poly) {
          const pts = ring.map(([x, y]) => toXY(chart.west + x * chart.step, chart.north - y * chart.step));
          rings.push({ level: c.value, pts });
        }
      }
    }
    const fronts = chart.fronts.map((f) => ({ type: f.type, pts: f.points.map(([lon, lat]) => toXY(lon, lat)) }));
    const centers = chart.centers
      .map((c) => ({ ...c, xy: toXY(c.lon, c.lat) }))
      .filter((c) => c.xy[0] > 12 && c.xy[0] < W - 12 && c.xy[1] > 12 && c.xy[1] < H - 12);
    return { rings, labels: pickLabels(rings, { w: W, h: H, margin: 18 }), fronts, centers };
  }, [chart, view]);

  return (
    <div className="synoptic">
      <div className="card-head">
        <h3>Mapa de frentes inferido</h3>
        {chart && <span className="muted small">12 UTC · {fmtDate(chart.validTime)}</span>}
      </div>
      <div className="synoptic-box">
        <svg viewBox={`0 0 ${W} ${H}`} role="img" aria-label="Mapa sinóptico de presión y frentes inferidos">
          <defs>
            <clipPath id="syn-clip">
              <rect x="0" y="0" width={W} height={H} rx="8" />
            </clipPath>
          </defs>
          <g clipPath="url(#syn-clip)">
            <rect x="0" y="0" width={W} height={H} fill="#e8f1fb" />
            {land && <path d={view.path(land) ?? ''} fill="#f4f1e6" stroke="#9aa5b1" strokeWidth="0.6" />}
            <path d={view.path(geoGraticule10()) ?? ''} fill="none" stroke="#94a3b8" strokeWidth="0.4" strokeDasharray="2 4" />
            {drawn && (
              <>
                <g fill="none" stroke="#475569" strokeLinejoin="round">
                  {drawn.rings.map((r, i) => (
                    <path key={i} d={linePath(r.pts)} strokeWidth={r.level % 20 === 0 ? 1.3 : 0.7} />
                  ))}
                </g>
                <g fontSize="13" fill="#334155" textAnchor="middle" fontWeight="600">
                  {drawn.labels.map((l, i) => (
                    <text
                      key={i}
                      transform={`translate(${l.x.toFixed(1)},${l.y.toFixed(1)}) rotate(${l.angle.toFixed(0)})`}
                      dy="4"
                      stroke="#f4f1e6"
                      strokeWidth="3"
                      paintOrder="stroke"
                    >
                      {l.level}
                    </text>
                  ))}
                </g>
                {drawn.fronts.map((f, i) => (
                  <g key={i} data-front={f.type}>
                    <path
                      d={linePath(f.pts)}
                      fill="none"
                      stroke={f.type === 'warm' ? WARM : f.type === 'cold' ? COLD : '#7c3aed'}
                      strokeWidth="2.4"
                      strokeLinejoin="round"
                    />
                    {frontMarks(f.pts, f.type).map((m, k) => (
                      <path
                        key={k}
                        d={markPath(m)}
                        fill={m.kind === 'triangle' ? COLD : WARM}
                        stroke="none"
                      />
                    ))}
                  </g>
                ))}
                {drawn.centers.map((c, i) => (
                  <g key={i} transform={`translate(${c.xy[0].toFixed(1)},${c.xy[1].toFixed(1)})`} data-center={c.type}>
                    <text
                      textAnchor="middle"
                      fontSize="34"
                      fontWeight="800"
                      fill={c.type === 'A' ? COLD : WARM}
                      stroke="#fff"
                      strokeWidth="3"
                      paintOrder="stroke"
                    >
                      {c.type}
                    </text>
                    <text textAnchor="middle" y="17" fontSize="14" fontWeight="700" fill="#1e293b" stroke="#fff" strokeWidth="3" paintOrder="stroke">
                      {c.hPa}
                    </text>
                  </g>
                ))}
              </>
            )}
          </g>
        </svg>
        {(loading || error) && (
          <div className="synoptic-msg" role="status">
            {loading ? 'Cargando mapa…' : `Mapa no disponible: ${error}`}
          </div>
        )}
      </div>
      <p className="muted small synoptic-note">
        Isobaras cada 4 hPa del modelo ECMWF IFS. Los frentes (▲ frío, ◗ cálido, estacionario alterno) se infieren
        automáticamente del gradiente térmico a 850 hPa y el viento; no es un análisis de meteorólogo y no incluye
        oclusiones.
      </p>
    </div>
  );
}
