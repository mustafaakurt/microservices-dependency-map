import type {
  ApiError,
  CriticalityResponse,
  GraphParams,
  GraphResponse,
  ImpactParams,
  ImpactResponse,
  IngestStatus,
} from './types';
import { ApiRequestError } from './errors';
import { createMockClient } from './mock';

export { ApiRequestError };

export type ApiMode = 'mock' | 'real';

export interface ApiConfig {
  mode: ApiMode;
  baseUrl: string;
}

export interface ApiClient {
  getGraph(params?: GraphParams): Promise<GraphResponse>;
  getImpact(params: ImpactParams): Promise<ImpactResponse>;
  getCriticality(): Promise<CriticalityResponse>;
  getIngestStatus(): Promise<IngestStatus>;
}

const DEFAULT_BASE_URL = 'http://localhost:8080/api/v1';

/** Mock/gerçek geçişi tek ayardır: VITE_API_MODE. Tanımsızsa mock. */
export function readApiConfig(env: Record<string, string | boolean | undefined>): ApiConfig {
  const mode = env.VITE_API_MODE === 'real' ? 'real' : 'mock';
  const rawBase = typeof env.VITE_API_BASE_URL === 'string' ? env.VITE_API_BASE_URL.trim() : '';
  return { mode, baseUrl: (rawBase || DEFAULT_BASE_URL).replace(/\/+$/, '') };
}

function isApiError(value: unknown): value is ApiError {
  if (typeof value !== 'object' || value === null) return false;
  const v = value as Record<string, unknown>;
  return typeof v.status === 'number' && typeof v.code === 'string' && typeof v.message === 'string';
}

function toQuery(params: Record<string, string | number | boolean | undefined>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined) search.set(key, String(value));
  }
  const text = search.toString();
  return text ? `?${text}` : '';
}

export function createHttpClient(baseUrl: string, fetchImpl: typeof fetch = fetch): ApiClient {
  async function get<T>(path: string): Promise<T> {
    let response: Response;
    try {
      response = await fetchImpl(`${baseUrl}${path}`, { headers: { Accept: 'application/json' } });
    } catch {
      throw new ApiRequestError({
        status: 0,
        code: 'NETWORK_ERROR',
        message: 'API adresine ulaşılamadı',
        hint: `Backend çalışıyor mu? Adres: ${baseUrl}`,
      });
    }

    if (!response.ok) {
      let body: unknown = null;
      try {
        body = await response.json();
      } catch {
        // Gövde JSON değilse aşağıdaki genel hataya düşülür.
      }
      if (isApiError(body)) {
        throw new ApiRequestError({ ...body, hint: body.hint ?? '' });
      }
      throw new ApiRequestError({
        status: response.status,
        code: 'HTTP_ERROR',
        message: `Beklenmeyen yanıt: HTTP ${response.status}`,
        hint: 'Yanıt sözleşmedeki hata biçiminde değil',
      });
    }
    return (await response.json()) as T;
  }

  return {
    getGraph: (params = {}) => get<GraphResponse>(`/graph${toQuery({ ...params })}`),
    getImpact: (params) => get<ImpactResponse>(`/impact${toQuery({ ...params })}`),
    getCriticality: () => get<CriticalityResponse>('/criticality'),
    getIngestStatus: () => get<IngestStatus>('/ingest/status'),
  };
}

export function createApiClient(config: ApiConfig): ApiClient {
  return config.mode === 'real' ? createHttpClient(config.baseUrl) : createMockClient();
}

export const apiConfig = readApiConfig(import.meta.env);
export const api = createApiClient(apiConfig);
