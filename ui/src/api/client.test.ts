import { describe, expect, it, vi } from 'vitest';
import errorExample from '../../../docs/api-examples/error.json';
import { ApiRequestError, createApiClient, createHttpClient, readApiConfig } from './client';
import type { ApiClient } from './client';

function jsonResponse(body: unknown, status: number): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('readApiConfig', () => {
  it('ayar yoksa gerçek moda ve varsayılan adrese düşer', () => {
    expect(readApiConfig({})).toEqual({ mode: 'real', baseUrl: 'http://localhost:8080/api/v1' });
  });

  it('adres VITE_API_BASE_URL ortam değişkeninden gelir', () => {
    expect(readApiConfig({ VITE_API_BASE_URL: 'http://api.test:9000/api/v1/' })).toEqual({
      mode: 'real',
      baseUrl: 'http://api.test:9000/api/v1',
    });
  });

  // Compose'daki arayüz imajı göreli /api/v1 ile derlenir; nginx aynı kaynaktan platforma iletir (G3).
  it('göreli adres korunur ve istek aynı kaynaktaki yola gider', async () => {
    const config = readApiConfig({ VITE_API_BASE_URL: '/api/v1/' });
    expect(config).toEqual({ mode: 'real', baseUrl: '/api/v1' });

    const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(jsonResponse([], 200)));
    await createApiClient(config, { fetchImpl: fetchMock }).getCriticality();
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/v1/criticality');
  });

  it('mock yalnızca geliştirme modunda VITE_API_MODE=mock ile seçilir', () => {
    expect(readApiConfig({ DEV: true, VITE_API_MODE: 'mock' }).mode).toBe('mock');
    expect(readApiConfig({ DEV: false, VITE_API_MODE: 'mock' }).mode).toBe('real');
    expect(readApiConfig({ DEV: true }).mode).toBe('real');
  });
});

describe('createApiClient', () => {
  it('gerçek modda harita ve kritiklik için /graph ve /criticality çağrılır', async () => {
    const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(jsonResponse([], 200)));
    const client = createApiClient({ mode: 'real', baseUrl: 'http://api.test/api/v1' }, { fetchImpl: fetchMock });

    await client.getGraph();
    await client.getCriticality();
    await client.getCycles();

    expect(client.mode).toBe('real');
    expect(fetchMock.mock.calls.map((call) => call[0])).toEqual([
      'http://api.test/api/v1/graph',
      'http://api.test/api/v1/criticality',
      'http://api.test/api/v1/cycles',
    ]);
  });

  it('mock modda örnek veri tembel yüklenir, fetch çağrılmaz', async () => {
    const getCriticality = vi.fn().mockResolvedValue([]);
    const loadMock = vi.fn().mockResolvedValue({
      createMockClient: () => ({ getCriticality }) as unknown as ApiClient,
    });
    const fetchMock = vi.fn();
    const client = createApiClient({ mode: 'mock', baseUrl: 'x' }, { fetchImpl: fetchMock, loadMock });

    expect(loadMock).not.toHaveBeenCalled();
    await client.getCriticality();

    expect(client.mode).toBe('mock');
    expect(loadMock).toHaveBeenCalledTimes(1);
    expect(getCriticality).toHaveBeenCalledTimes(1);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('mock yükleyicisi yoksa (production derlemesi) gerçek moda düşer', () => {
    const client = createApiClient({ mode: 'mock', baseUrl: 'x' }, { fetchImpl: vi.fn(), loadMock: null });
    expect(client.mode).toBe('real');
  });
});

describe('createHttpClient', () => {
  it('sözleşmedeki hata gövdesini ApiRequestError olarak çözer', async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(errorExample, 404));
    const client = createHttpClient('http://api.test/api/v1', fetchMock);

    const error = await client.getImpact({ service: 'acount' }).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiRequestError);
    expect((error as ApiRequestError).apiError).toEqual(errorExample);
    expect(fetchMock).toHaveBeenCalledWith(
      'http://api.test/api/v1/impact?service=acount',
      expect.anything(),
    );
  });

  it('ağ hatasını da aynı hata biçimine çevirir', async () => {
    const client = createHttpClient('http://api.test/api/v1', vi.fn().mockRejectedValue(new TypeError('fail')));

    const error = (await client.getCriticality().catch((e: unknown) => e)) as ApiRequestError;

    expect(error.apiError.code).toBe('NETWORK_ERROR');
    expect(error.apiError.hint).toContain('http://api.test/api/v1');
  });

  it('parametreleri sorgu dizgisine yazar', async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse({ nodes: [], edges: [], generatedAt: '' }, 200));
    const client = createHttpClient('http://api.test/api/v1', fetchMock);

    await client.getGraph({ view: 'full', minConfidence: 7, includeExternal: false });

    expect(fetchMock).toHaveBeenCalledWith(
      'http://api.test/api/v1/graph?view=full&minConfidence=7&includeExternal=false',
      expect.anything(),
    );
  });

  it('servis detayı ve analiz parametreleri için /services/{name} ve /config çağrılır', async () => {
    const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(jsonResponse({}, 200)));
    const client = createHttpClient('http://api.test/api/v1', fetchMock);

    await client.getServiceDetail('core banking');
    await client.getConfig();

    expect(fetchMock.mock.calls.map((call) => call[0])).toEqual([
      'http://api.test/api/v1/services/core%20banking',
      'http://api.test/api/v1/config',
    ]);
  });

  it('ekipler için /teams çağrılır', async () => {
    const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(jsonResponse([], 200)));
    const client = createHttpClient('http://api.test/api/v1', fetchMock);

    await client.getTeams();

    expect(fetchMock.mock.calls.map((call) => call[0])).toEqual(['http://api.test/api/v1/teams']);
  });

  it('POST /ingest/refresh 202 dönünce çözülür', async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 202 }));
    const client = createHttpClient('http://api.test/api/v1', fetchMock);

    await expect(client.refreshIngest()).resolves.toBeUndefined();
    expect(fetchMock).toHaveBeenCalledWith(
      'http://api.test/api/v1/ingest/refresh',
      expect.objectContaining({ method: 'POST' }),
    );
  });

  it('POST /ingest/refresh 409 dönünce INGEST_RUNNING hatası verir', async () => {
    const body = { status: 409, code: 'INGEST_RUNNING', message: 'Toplama zaten calisiyor', hint: 'Bekleyin' };
    const client = createHttpClient('http://api.test/api/v1', vi.fn().mockResolvedValue(jsonResponse(body, 409)));

    const error = (await client.refreshIngest().catch((e: unknown) => e)) as ApiRequestError;

    expect(error).toBeInstanceOf(ApiRequestError);
    expect(error.apiError.code).toBe('INGEST_RUNNING');
  });
});
