import { useEffect, useRef, useState } from 'react';
import { api } from '../api';
import type { MunicipalityItem } from '../types';

interface Props {
  province: string;
  onSelect: (m: MunicipalityItem) => void;
}

export function MunicipalitySearch({ province, onSelect }: Props) {
  const [query, setQuery] = useState('');
  const [items, setItems] = useState<MunicipalityItem[]>([]);
  const [open, setOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const boxRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setQuery('');
  }, [province]);

  useEffect(() => {
    const ctrl = new AbortController();
    const timer = setTimeout(() => {
      api
        .municipalities(province, query, ctrl.signal)
        .then((r) => {
          setItems(r);
          setError(null);
        })
        .catch((e: Error) => e.name !== 'AbortError' && setError(e.message));
    }, 150);
    return () => {
      clearTimeout(timer);
      ctrl.abort();
    };
  }, [province, query]);

  useEffect(() => {
    const close = (e: MouseEvent) => {
      if (!boxRef.current?.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener('mousedown', close);
    return () => document.removeEventListener('mousedown', close);
  }, []);

  return (
    <div className="search" ref={boxRef}>
      <input
        type="search"
        placeholder="Buscar municipio…"
        value={query}
        onChange={(e) => {
          setQuery(e.target.value);
          setOpen(true);
        }}
        onFocus={() => setOpen(true)}
        aria-label="Buscar municipio"
      />
      {error && <div className="error">{error}</div>}
      {open && items.length > 0 && (
        <ul className="suggestions">
          {items.map((m) => (
            <li key={m.ine}>
              <button
                type="button"
                onClick={() => {
                  setQuery(m.name);
                  setOpen(false);
                  onSelect(m);
                }}
              >
                {m.name} <span className="muted">{Math.round(m.altitude)} m</span>
              </button>
            </li>
          ))}
        </ul>
      )}
      {open && items.length === 0 && !error && <div className="muted pad">Sin resultados</div>}
    </div>
  );
}
