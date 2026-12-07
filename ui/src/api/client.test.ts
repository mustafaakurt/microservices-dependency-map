import { describe, expect, it, vi } from 'vitest';
import errorExample from '../../../docs/api-examples/error.json';
import { ApiRequestError, createHttpClient, readApiConfig } from './client';

function jsonResponse(body: unknown, status: number): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('readApiConfig', () => {
  it('ayar yoksa mock moda ve varsayılan adrese düşer', () => {
    expect(readApiConfig({})).toEqual({ mode: 'mock', baseUrl: 'http://localhost:8080/api/v1' });
  });

  it('VITE_API_MODE=real ile gerçek moda geçer, adres ortam değişkeninden gelir', () => {
    expect(
      readApiConfig({ VITE_API_MODE: 'real', VITE_API_BASE_URL: 'http://api.test:9000/api/v1/' }),
    ).toEqual({ mode: 'real', baseUrl: 'http://api.test:9000/api/v1' });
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
});
