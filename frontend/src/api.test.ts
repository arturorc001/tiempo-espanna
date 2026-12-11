import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from './api';

function mockFetch(ok: boolean, body: unknown, status = 200) {
  const f = vi.fn().mockResolvedValue({ ok, status, json: () => Promise.resolve(body) });
  vi.stubGlobal('fetch', f);
  return f;
}

describe('api client', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('builds the expected URLs', async () => {
    const f = mockFetch(true, []);
    await api.provinces();
    await api.municipalities('18', 'Alhama de G', undefined);
    await api.forecast('18087');
    expect(f.mock.calls.map((c) => c[0])).toEqual([
      '/api/provinces',
      '/api/provinces/18/municipalities?limit=30&q=Alhama%20de%20G',
      '/api/municipalities/18087/forecast?days=7',
    ]);
  });

  it('throws the server error message on non-2xx responses', async () => {
    mockFetch(false, { error: 'Municipio desconocido: 1' }, 404);
    await expect(api.forecast('1')).rejects.toThrow('Municipio desconocido: 1');
  });

  it('falls back to the status code when the body is not JSON', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: false, status: 502, json: () => Promise.reject(new Error('x')) }));
    await expect(api.status()).rejects.toThrow('Error 502');
  });
});
