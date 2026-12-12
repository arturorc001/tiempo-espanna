import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { App } from './App';
import { makeForecast } from './test/fixtures';

// ECharts necesita canvas: se sustituye por un marcador que expone el número de puntos.
vi.mock('./charts/Chart', () => ({
  Chart: ({ option }: { option: { series: unknown } }) => {
    const s = (Array.isArray(option.series) ? option.series[0] : option.series) as { data: unknown[] };
    return <div data-testid="chart" data-points={s.data.length} />;
  },
}));

vi.mock('./components/SpainMap', () => ({
  SpainMap: ({ onSelect }: { onSelect: (c: string, n: string) => void }) => (
    <button onClick={() => onSelect('18', 'Granada')}>mapa-granada</button>
  ),
}));

vi.mock('./api', () => ({
  api: { status: vi.fn(), overview: vi.fn(), provinces: vi.fn(), municipalities: vi.fn(), forecast: vi.fn() },
}));
import { api } from './api';

describe('App', () => {
  beforeEach(() => {
    vi.mocked(api.status).mockResolvedValue({ ready: true, runTime: '2026-12-11T00:00:00Z' });
    vi.mocked(api.overview).mockResolvedValue([]);
    vi.mocked(api.municipalities).mockResolvedValue([
      { ine: '18087', name: 'Granada', lat: 37.1, lon: -3.6, altitude: 693 },
    ]);
    vi.mocked(api.forecast).mockReset();
    vi.mocked(api.forecast).mockResolvedValue(makeForecast());
    window.history.pushState({}, '', '/');
  });

  async function openGranada() {
    const user = userEvent.setup();
    render(<App />);
    await user.click(screen.getByText('mapa-granada'));
    await user.click(await screen.findByLabelText('Buscar municipio'));
    await user.click(await screen.findByRole('button', { name: /^Granada/ }));
    await screen.findAllByTestId('chart');
    return user;
  }

  it('shows the placeholder until a province and municipality are chosen', async () => {
    const user = userEvent.setup();
    render(<App />);
    expect(screen.queryByLabelText('Buscar municipio')).not.toBeInTheDocument();
    await user.click(screen.getByText('mapa-granada'));
    expect(screen.getByRole('tab', { name: 'Provincias' })).toHaveAttribute('aria-selected', 'true');
    expect(await screen.findByLabelText('Buscar municipio')).toBeInTheDocument();
  });

  it('warns when the model run is not ready', async () => {
    vi.mocked(api.status).mockResolvedValue({ ready: false });
    render(<App />);
    expect(await screen.findByText(/aún no disponibles/)).toBeInTheDocument();
  });

  it('fetches the forecast once for 7 days and renders one chart per tab', async () => {
    await openGranada();
    expect(api.forecast).toHaveBeenCalledTimes(1);
    expect(vi.mocked(api.forecast).mock.calls[0][0]).toBe('18087');
    expect(screen.getAllByTestId('chart')).toHaveLength(1);
    const user = userEvent.setup();
    for (const [tab, title] of [
      ['Temperatura', /Temperatura \(/],
      ['Niebla', /niebla/],
      ['Lluvia', /Precipitación/],
      ['Cielo', /Estado del cielo/],
      ['Viento', /Viento \(/],
      ['T 850 hPa', /850 hPa/],
      ['T 500 hPa', /500 hPa \(°C/],
      ['Anomalía Z500', /Anomalía de geopotencial/],
    ] as const) {
      await user.click(screen.getByRole('tab', { name: tab }));
      expect(screen.getByRole('tab', { name: tab })).toHaveAttribute('aria-selected', 'true');
      expect(screen.getByRole('heading', { name: title })).toBeInTheDocument();
    }
    expect(screen.getByText(/693 m/)).toBeInTheDocument();
    expect(screen.getByText(/\+2\.3 °C/)).toBeInTheDocument();
  });

  it('changing the number of days slices the data locally without new requests', async () => {
    const user = await openGranada();
    const points = () => screen.getAllByTestId('chart').map((c) => Number(c.getAttribute('data-points')));
    expect(points()).toEqual([72]); // 3 días por defecto
    const group = screen.getByRole('group', { name: 'Días de previsión' });
    await user.click(within(group).getByRole('button', { name: '1' }));
    expect(points()).toEqual([24]);
    await user.click(within(group).getByRole('button', { name: '7' }));
    expect(points()).toEqual([168]);
    expect(api.forecast).toHaveBeenCalledTimes(1);
  });

  it('shows the low-resolution banner only when days 6-7 are visible', async () => {
    const user = await openGranada();
    const group = screen.getByRole('group', { name: 'Días de previsión' });
    expect(screen.queryByText(/pasos de 6 h/)).not.toBeInTheDocument();
    await user.click(within(group).getByRole('button', { name: '6' }));
    expect(screen.getByText(/pasos de 6 h/)).toBeInTheDocument();
    await user.click(within(group).getByRole('button', { name: '5' }));
    expect(screen.queryByText(/pasos de 6 h/)).not.toBeInTheDocument();
  });

  it('shows a single reliability banner when low-resolution days are visible', async () => {
    const user = await openGranada();
    await user.click(within(screen.getByRole('group', { name: 'Días de previsión' })).getByRole('button', { name: '7' }));
    expect(screen.getAllByText(/pasos de 6 h/)).toHaveLength(1);
    expect(screen.queryByText('aviso del servidor')).not.toBeInTheDocument();
  });

  it('shows the error returned by the forecast API', async () => {
    vi.mocked(api.forecast).mockRejectedValue(new Error('Datos del modelo aún no disponibles'));
    const user = userEvent.setup();
    render(<App />);
    await user.click(screen.getByText('mapa-granada'));
    await user.click(await screen.findByLabelText('Buscar municipio'));
    await user.click(await screen.findByRole('button', { name: /^Granada/ }));
    await waitFor(() => expect(screen.getAllByText('Datos del modelo aún no disponibles').length).toBeGreaterThan(0));
    expect(screen.queryByTestId('chart')).not.toBeInTheDocument();
  });

  it('opens a municipality directly from ?ine=', async () => {
    window.history.pushState({}, '', '/?ine=18087');
    render(<App />);
    await screen.findAllByTestId('chart');
    expect(vi.mocked(api.forecast).mock.calls[0][0]).toBe('18087');
  });

  it('shows only the forecast after choosing a municipality and goes back to provinces', async () => {
    const user = await openGranada();
    expect(screen.queryByText('mapa-granada')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /Volver a provincias/ }));
    expect(screen.queryByTestId('chart')).not.toBeInTheDocument();
    expect(screen.getByText('mapa-granada')).toBeInTheDocument();
  });
});
