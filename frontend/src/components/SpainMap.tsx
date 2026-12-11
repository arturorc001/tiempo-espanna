import { useEffect, useMemo, useState } from 'react';
import { geoPath } from 'd3-geo';
import { geoConicConformalSpain } from 'd3-composite-projections';
import { feature } from 'topojson-client';
import type { FeatureCollection, Geometry } from 'geojson';
import type { Topology } from 'topojson-specification';

import { tempColor } from '../lib/weather';

interface Props {
  selected: string | null;
  onSelect: (code: string, name: string) => void;
  /** Temperatura máx. por código de provincia para colorear el mapa. */
  values?: Record<string, number>;
  marker?: { lat: number; lon: number } | null;
}

type Props2 = { name: string };
const W = 620;
const H = 540;

export function SpainMap({ selected, onSelect, values, marker }: Props) {
  const [data, setData] = useState<FeatureCollection<Geometry, Props2> | null>(null);
  const [hover, setHover] = useState<string | null>(null);

  useEffect(() => {
    fetch('/data/provincias.topo.json')
      .then((r) => r.json())
      .then((topo: Topology) => {
        setData(feature(topo, topo.objects.provinces) as unknown as FeatureCollection<Geometry, Props2>);
      });
  }, []);

  const { paths, border, project } = useMemo(() => {
    if (!data) return { paths: [], border: '', project: null };
    const projection = geoConicConformalSpain();
    projection.fitExtent(
      [
        [8, 8],
        [W - 8, H - 8],
      ],
      data,
    );
    const path = geoPath(projection);
    return {
      paths: data.features.map((f) => ({
        code: String((f as unknown as { id: string | number }).id).padStart(2, '0'),
        name: f.properties.name,
        d: path(f) ?? '',
      })),
      border: projection.getCompositionBorders(),
      project: (lat: number, lon: number) => projection([lon, lat]),
    };
  }, [data]);

  const hovered = paths.find((p) => p.code === hover);
  const hoveredValue = hovered ? values?.[hovered.code] : undefined;
  const pin = marker && project ? project(marker.lat, marker.lon) : null;

  return (
    <div className="map-wrap">
      <svg viewBox={`0 0 ${W} ${H}`} role="img" aria-label="Mapa de provincias de España">
        {paths.map((p) => {
          const v = values?.[p.code];
          return (
            <path
              key={p.code}
              d={p.d}
              className={'prov' + (p.code === selected ? ' selected' : '')}
              style={v !== undefined ? { fill: tempColor(v) } : undefined}
              onMouseEnter={() => setHover(p.code)}
              onMouseLeave={() => setHover(null)}
              onClick={() => onSelect(p.code, p.name)}
            >
              <title>{p.name}</title>
            </path>
          );
        })}
        {border && <path d={border} className="canarias-border" />}
        {pin && (
          <g className="pin" transform={`translate(${pin[0]},${pin[1]})`} pointerEvents="none">
            <circle r="9" className="pin-halo" />
            <circle r="4.5" className="pin-dot" />
          </g>
        )}
      </svg>
      <div className="map-hint">
        {hovered ? (
          <>
            <strong>{hovered.name}</strong>
            {hoveredValue !== undefined && <> · máx. {Math.round(hoveredValue)} °C</>}
          </>
        ) : (
          'Selecciona una provincia'
        )}
      </div>
    </div>
  );
}
