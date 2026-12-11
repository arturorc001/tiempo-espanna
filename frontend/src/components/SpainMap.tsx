import { useEffect, useMemo, useState } from 'react';
import { geoPath } from 'd3-geo';
import { geoConicConformalSpain } from 'd3-composite-projections';
import { feature } from 'topojson-client';
import type { FeatureCollection, Geometry } from 'geojson';
import type { Topology } from 'topojson-specification';

interface Props {
  selected: string | null;
  onSelect: (code: string, name: string) => void;
}

type Props2 = { name: string };
const W = 620;
const H = 540;

export function SpainMap({ selected, onSelect }: Props) {
  const [data, setData] = useState<FeatureCollection<Geometry, Props2> | null>(null);
  const [hover, setHover] = useState<string | null>(null);

  useEffect(() => {
    fetch('/data/provincias.topo.json')
      .then((r) => r.json())
      .then((topo: Topology) => {
        setData(feature(topo, topo.objects.provinces) as unknown as FeatureCollection<Geometry, Props2>);
      });
  }, []);

  const { paths, border } = useMemo(() => {
    if (!data) return { paths: [], border: '' };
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
    };
  }, [data]);

  const hovered = paths.find((p) => p.code === hover);

  return (
    <div className="map-wrap">
      <svg viewBox={`0 0 ${W} ${H}`} role="img" aria-label="Mapa de provincias de España">
        {paths.map((p) => (
          <path
            key={p.code}
            d={p.d}
            className={'prov' + (p.code === selected ? ' selected' : '')}
            onMouseEnter={() => setHover(p.code)}
            onMouseLeave={() => setHover(null)}
            onClick={() => onSelect(p.code, p.name)}
          >
            <title>{p.name}</title>
          </path>
        ))}
        {border && <path d={border} className="canarias-border" />}
      </svg>
      <div className="map-hint">{hovered ? hovered.name : 'Selecciona una provincia'}</div>
    </div>
  );
}
