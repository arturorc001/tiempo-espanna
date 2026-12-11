import { render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { SynopticMap } from './SynopticMap';

const synoptic = vi.fn();
vi.mock('../api', () => ({ api: { synoptic: (...a: unknown[]) => synoptic(...a) } }));

const ni = 40;
const nj = 30;
const chart = {
  runTime: '2026-12-11T12:00:00Z',
  validTime: '2026-12-12T12:00:00Z',
  north: 60,
  west: -30,
  step: 1,
  ni,
  nj,
  msl: Array.from({ length: ni * nj }, (_, k) => 1000 + (k % ni) * 0.8),
  centers: [{ type: 'B' as const, lat: 50, lon: -10, hPa: 985 }],
  fronts: [
    {
      type: 'cold' as const,
      points: [
        [-20, 50],
        [-10, 52],
        [0, 53],
      ] as [number, number][],
    },
  ],
};

describe('SynopticMap', () => {
  beforeEach(() => {
    synoptic.mockReset();
    vi.stubGlobal('fetch', vi.fn(() => Promise.reject(new Error('sin red'))));
  });

  it('pide el mapa de la fecha y dibuja frentes y centros', async () => {
    synoptic.mockResolvedValue(chart);
    const { container } = render(<SynopticMap date="2026-12-12" />);
    await waitFor(() => expect(container.querySelector('[data-front="cold"]')).not.toBeNull());
    expect(synoptic).toHaveBeenCalledWith('2026-12-12', expect.anything());
    expect(container.querySelector('[data-center="B"]')?.textContent).toContain('985');
    expect(screen.getByText(/12 UTC · 12\/12\/2026/)).toBeTruthy();
  });

  it('muestra el error cuando el mapa no está disponible', async () => {
    synoptic.mockRejectedValue(new Error('Mapa de frentes aún no disponible'));
    render(<SynopticMap date="2026-12-12" />);
    expect(await screen.findByText(/Mapa no disponible: Mapa de frentes aún no disponible/)).toBeTruthy();
  });
});
