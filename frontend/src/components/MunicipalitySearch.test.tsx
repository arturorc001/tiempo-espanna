import { describe, expect, it, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MunicipalitySearch } from './MunicipalitySearch';

vi.mock('../api', () => ({ api: { municipalities: vi.fn() } }));
import { api } from '../api';

const items = [
  { ine: '18087', name: 'Granada', lat: 37.1, lon: -3.6, altitude: 693 },
  { ine: '18013', name: 'Alhama de Granada', lat: 37, lon: -3.9, altitude: 895 },
];

describe('MunicipalitySearch', () => {
  beforeEach(() => {
    vi.mocked(api.municipalities).mockReset();
    vi.mocked(api.municipalities).mockResolvedValue(items);
  });

  it('queries the province with the typed text and lists results with altitude', async () => {
    const user = userEvent.setup();
    render(<MunicipalitySearch province="18" onSelect={() => {}} />);
    await user.type(screen.getByLabelText('Buscar municipio'), 'gran');
    expect(await screen.findByText(/Alhama de Granada/)).toBeInTheDocument();
    expect(screen.getByText('895 m')).toBeInTheDocument();
    await waitFor(() => expect(api.municipalities).toHaveBeenLastCalledWith('18', 'gran', expect.anything()));
  });

  it('debounces: typing quickly does not fire a request per key', async () => {
    const user = userEvent.setup({ delay: 10 });
    render(<MunicipalitySearch province="18" onSelect={() => {}} />);
    await screen.findByLabelText('Buscar municipio');
    await waitFor(() => expect(api.municipalities).toHaveBeenCalled());
    vi.mocked(api.municipalities).mockClear();
    await user.type(screen.getByLabelText('Buscar municipio'), 'granad');
    await waitFor(() => expect(api.municipalities).toHaveBeenCalled());
    expect(vi.mocked(api.municipalities).mock.calls.length).toBeLessThan(3);
  });

  it('calls onSelect with the chosen municipality, fills the input and closes the list', async () => {
    const onSelect = vi.fn();
    const user = userEvent.setup();
    render(<MunicipalitySearch province="18" onSelect={onSelect} />);
    await user.click(screen.getByLabelText('Buscar municipio'));
    await user.click(await screen.findByRole('button', { name: /^Granada/ }));
    expect(onSelect).toHaveBeenCalledWith(items[0]);
    expect(screen.getByLabelText('Buscar municipio')).toHaveValue('Granada');
    expect(screen.queryByRole('button', { name: /Alhama/ })).not.toBeInTheDocument();
  });

  it('shows an empty-state message when nothing matches', async () => {
    vi.mocked(api.municipalities).mockResolvedValue([]);
    const user = userEvent.setup();
    render(<MunicipalitySearch province="18" onSelect={() => {}} />);
    await user.type(screen.getByLabelText('Buscar municipio'), 'zzz');
    expect(await screen.findByText('Sin resultados')).toBeInTheDocument();
  });

  it('shows the error message when the API fails', async () => {
    vi.mocked(api.municipalities).mockRejectedValue(new Error('Provincia desconocida: 99'));
    render(<MunicipalitySearch province="99" onSelect={() => {}} />);
    expect(await screen.findByText('Provincia desconocida: 99')).toBeInTheDocument();
  });

  it('clears the text when the province changes', async () => {
    const user = userEvent.setup();
    const { rerender } = render(<MunicipalitySearch province="18" onSelect={() => {}} />);
    await user.type(screen.getByLabelText('Buscar municipio'), 'gra');
    rerender(<MunicipalitySearch province="29" onSelect={() => {}} />);
    await waitFor(() => expect(screen.getByLabelText('Buscar municipio')).toHaveValue(''));
  });
});
