import { vi } from 'vitest';
import type { Mock } from 'vitest';
import type { ApiClient } from '../api/client';
import { examples } from '../api/mock';
import type { IngestStatus } from '../api/types';

type FakeClient = { mode: 'real' } & {
  [K in Exclude<keyof ApiClient, 'mode'>]: Mock<ApiClient[K]>;
};

/** Her metodu vi.fn olan, varsayılan olarak örnek yanıtları dönen sahte gerçek-mod istemcisi. */
export function createFakeClient(overrides: Partial<FakeClient> = {}): FakeClient {
  return {
    mode: 'real',
    getGraph: vi.fn<ApiClient['getGraph']>().mockResolvedValue(examples.graph),
    getImpact: vi.fn<ApiClient['getImpact']>().mockResolvedValue(examples.impact),
    getServiceDetail: vi.fn<ApiClient['getServiceDetail']>().mockResolvedValue(examples.serviceDetail),
    getConfig: vi.fn<ApiClient['getConfig']>().mockResolvedValue(examples.config),
    getCriticality: vi.fn<ApiClient['getCriticality']>().mockResolvedValue(examples.criticality),
    getCycles: vi.fn<ApiClient['getCycles']>().mockResolvedValue(examples.cycles),
    getTeams: vi.fn<ApiClient['getTeams']>().mockResolvedValue(examples.teams),
    getIngestStatus: vi.fn<ApiClient['getIngestStatus']>().mockResolvedValue(examples.ingestStatus),
    refreshIngest: vi.fn<ApiClient['refreshIngest']>().mockResolvedValue(undefined),
    ...overrides,
  };
}

export function ingestStatus(patch: Partial<IngestStatus> = {}): IngestStatus {
  return { ...structuredClone(examples.ingestStatus), ...patch };
}
