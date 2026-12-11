import type { Day } from '../types';
import { dayIcon, maxWind, shortDay, tempColor } from '../lib/weather';

interface Props {
  days: Day[];
  active: number;
  onSelect: (index: number) => void;
}

export function DaySummary({ days, active, onSelect }: Props) {
  return (
    <div className="day-cards" role="list">
      {days.map((d, i) => {
        const { weekday, date } = shortDay(d.date);
        const { icon, label } = dayIcon(d);
        const wind = maxWind(d);
        return (
          <button
            key={d.date}
            role="listitem"
            type="button"
            className={'day-card' + (i === active ? ' active' : '')}
            onClick={() => onSelect(i)}
            title={d.lowResolution ? 'Pasos de 6 h: mayor incertidumbre' : undefined}
          >
            <span className="dc-weekday">{i === 0 ? 'Hoy' : weekday}</span>
            <span className="dc-date">{date}</span>
            <span className="dc-icon" aria-hidden>
              {icon}
            </span>
            <span className="dc-label">{label}</span>
            <span className="dc-temps">
              <b style={{ color: tempColor(d.tempMax) }}>{Math.round(d.tempMax)}°</b>
              <span className="muted">{Math.round(d.tempMin)}°</span>
            </span>
            <span className="dc-meta">💧 {d.precipTotalMm.toFixed(1)} mm</span>
            <span className="dc-meta">
              💨 {Math.round(wind.kmh)} km/h {wind.sector}
            </span>
            {d.lowResolution && <span className="dc-flag">⚠ más incierto</span>}
          </button>
        );
      })}
    </div>
  );
}
