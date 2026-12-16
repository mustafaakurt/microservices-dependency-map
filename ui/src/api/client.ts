import type {
  AnalysisConfig,
  ApiError,
  CriticalityResponse,
  CyclesResponse,
  GraphParams,
  GraphResponse,
  ImpactParams,
  ImpactResponse,
  IngestStatus,
  ServiceDetail,
  TeamsResponse,
} from './types';
import { ApiRequestError } from './errors';

export { ApiRequestError };

export type ApiMode = 'mock' | 'real';

export interface ApiConfig {
  mode: ApiMode;
  baseUrl: string;
}

export interface ApiClient {
  /** Üst çubuktaki mock rozeti bunu okur. */
  readonly mode: ApiMode;
  getGraph(params?: GraphParams): Promise<GraphResponse>;
  getImpact(params: ImpactParams): Promise<ImpactResponse>;
  getServiceDetail(name: string): Promise<ServiceDetail>;
  getConfig(): Promise<AnalysisConfig>;
  getCriticality(): Promise<CriticalityResponse>;
  getCycles(): Promise<CyclesResponse>;
  getTeams(): Promise<TeamsResponse>;
  getIngestStatus(): Promise<IngestStatus>;
  /** POST /ingest/refresh: 202'de çözülür, tur sürüyorsa 409 INGEST_RUNNING ile reddedilir. */
  refreshIngest(): Promise<void>;
}

const DEFAULT_BASE_URL = 'http://localhost:8080/api/v1';

/**
 * Varsayılan gerçek API'dir. Mock yalnızca geliştirme sunucusunda (DEV) VITE_API_MODE=mock ile seçilir;
 * production derlemesinde bu ayar yok sayılır.
 */
export function readApiConfig(env: Record<string, string | boolean | undefined>): ApiConfig {
  const mode = env.DEV === true && env.VITE_API_MODE === 'mock' ? 'mock' : 'real';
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
  async function send(path: string, method: 'GET' | 'POST'): Promise<Response> {
    let response: Response;
    try {
      response = await fetchImpl(`${baseUrl}${path}`, { method, headers: { Accept: 'application/json' } });
    } catch {
      throw new ApiRequestError({
        status: 0,
        code: 'NETWORK_ERROR',
        message: 'API adresine ulaşılamadı',
        hint: `Platform çalışıyor mu? Adres: ${baseUrl}`,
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
    return response;
  }

  async function get<T>(path: string): Promise<T> {
    return (await (await send(path, 'GET')).json()) as T;
  }

  return {
    mode: 'real',
    getGraph: (params = {}) => get<GraphResponse>(`/graph${toQuery({ ...params })}`),
    getImpact: (params) => get<ImpactResponse>(`/impact${toQuery({ ...params })}`),
    getServiceDetail: (name) => get<ServiceDetail>(`/services/${encodeURIComponent(name)}`),
    getConfig: () => get<AnalysisConfig>('/config'),
    getCriticality: () => get<CriticalityResponse>('/criticality'),
    getCycles: () => get<CyclesResponse>('/cycles'),
    getTeams: () => get<TeamsResponse>('/teams'),
    getIngestStatus: () => get<IngestStatus>('/ingest/status'),
    refreshIngest: async () => {
      await send('/ingest/refresh', 'POST');
    },
  };
}

type MockModule = { createMockClient(): ApiClient };

/** Örnek veri yalnızca mock seçilince ve ilk çağrıda yüklenir. */
function createLazyMockClient(loadMock: () => Promise<MockModule>): ApiClient {
  let client: Promise<ApiClient> | null = null;
  const load = () => (client ??= loadMock().then((m) => m.createMockClient()));
  return {
    mode: 'mock',
    getGraph: (params) => load().then((c) => c.getGraph(params)),
    getImpact: (params) => load().then((c) => c.getImpact(params)),
    getServiceDetail: (name) => load().then((c) => c.getServiceDetail(name)),
    getConfig: () => load().then((c) => c.getConfig()),
    getCriticality: () => load().then((c) => c.getCriticality()),
    getCycles: () => load().then((c) => c.getCycles()),
    getTeams: () => load().then((c) => c.getTeams()),
    getIngestStatus: () => load().then((c) => c.getIngestStatus()),
    refreshIngest: () => load().then((c) => c.refreshIngest()),
  };
}

// import.meta.env.DEV production derlemesinde sabit false olur; Rollup bu dalı ve mock.ts'i
// (docs/api-examples/ verisiyle birlikte) derleme çıktısından tamamen atar.
const defaultLoadMock: (() => Promise<MockModule>) | null = import.meta.env.DEV ? () => import('./mock') : null;

export interface ApiClientDeps {
  fetchImpl?: typeof fetch;
  loadMock?: (() => Promise<MockModule>) | null;
}

export function createApiClient(config: ApiConfig, deps: ApiClientDeps = {}): ApiClient {
  const loadMock = deps.loadMock === undefined ? defaultLoadMock : deps.loadMock;
  if (config.mode === 'mock' && loadMock) return createLazyMockClient(loadMock);
  return createHttpClient(config.baseUrl, deps.fetchImpl);
}

export const apiConfig = readApiConfig(import.meta.env);
export const api = createApiClient(apiConfig);
