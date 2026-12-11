import { readFileSync } from 'node:fs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { SpainMap } from './SpainMap';

const topo = JSON.parse(readFileSync('public/data/provincias.topo.json', 'utf-8'));

describe('SpainMap', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ json: () => Promise.resolve(topo) }));
  });
  afterEach(() => vi.unstubAllGlobals());

  it('draws one path per province, including Canarias, with the Canarias inset border', async () => {
    const { container } = render(<SpainMap selected={null} onSelect={() => {}} />);
    await waitFor(() => expect(container.querySelectorAll('path.prov').length).toBeGreaterThanOrEqual(52));
    expect(container.querySelector('path.canarias-border')).not.toBeNull();
    for (const p of container.querySelectorAll('path.prov')) {
      expect(p.getAttribute('d')).toMatch(/^M/);
    }
  });

  it('click reports the 2-digit INE code and name of the province', async () => {
    const onSelect = vi.fn();
    const user = userEvent.setup();
    const { container } = render(<SpainMap selected={null} onSelect={onSelect} />);
    await waitFor(() => expect(container.querySelectorAll('path.prov').length).toBeGreaterThan(0));
    const granada = [...container.querySelectorAll('path.prov')].find((p) => p.textContent === 'Granada')!;
    await user.click(granada);
    expect(onSelect).toHaveBeenCalledWith('18', 'Granada');
    const tenerife = [...container.querySelectorAll('path.prov')].find((p) => /Tenerife/.test(p.textContent ?? ''))!;
    await user.click(tenerife);
    expect(onSelect).toHaveBeenLastCalledWith('38', expect.stringMatching(/Tenerife/));
  });

  it('colours provinces by value and draws the municipality marker', async () => {
    const { container } = render(
      <SpainMap selected={null} onSelect={() => {}} values={{ '18': 35, '27': -5 }} marker={{ lat: 37.18, lon: -3.6 }} />,
    );
    await waitFor(() => expect(container.querySelectorAll('path.prov').length).toBeGreaterThan(0));
    const fill = (name: string) =>
      (([...container.querySelectorAll('path.prov')].find((p) => p.textContent === name) as SVGElement).style.fill);
    expect(fill('Granada')).not.toBe('');
    expect(fill('Granada')).not.toBe(fill('Lugo'));
    expect(container.querySelector('g.pin')).not.toBeNull();
  });

  it('highlights the selected province and shows the hovered name', async () => {
    const user = userEvent.setup();
    const { container } = render(<SpainMap selected="18" onSelect={() => {}} />);
    await waitFor(() => expect(container.querySelectorAll('path.prov').length).toBeGreaterThan(0));
    const selected = container.querySelectorAll('path.prov.selected');
    expect(selected).toHaveLength(1);
    expect(selected[0].textContent).toBe('Granada');
    expect(screen.getByText('Selecciona una provincia')).toBeInTheDocument();
    const madrid = [...container.querySelectorAll('path.prov')].find((p) => p.textContent === 'Madrid')!;
    await user.hover(madrid);
    expect(screen.getAllByText('Madrid').length).toBeGreaterThan(0);
  });
});
