import { QueryClient, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef } from 'react';
import { useApiClient } from './ApiClientContext';
import { ApiRequestError } from './errors';
import type { GraphParams, ImpactParams, IngestStatus } from './types';

export const queryKeys = {
  graph: (params: GraphParams) => ['graph', params] as const,
  impact: (params: ImpactParams) => ['impact', params] as const,
  serviceDetail: (name: string) => ['service', name] as const,
  config: () => ['config'] as const,
  criticality: () => ['criticality'] as const,
  cycles: () => ['cycles'] as const,
  teams: () => ['teams'] as const,
  ingestStatus: () => ['ingestStatus'] as const,
};

export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 30_000,
        refetchOnWindowFocus: false,
        // 4xx yanıtlar (bilinmeyen servis, geçersiz parametre) tekrar denenince düzelmez.
        retry: (failureCount, error) => {
          if (error instanceof ApiRequestError && error.apiError.status >= 400 && error.apiError.status < 500) {
            return false;
          }
          return failureCount < 2;
        },
      },
    },
  });
}

export function useGraph(params: GraphParams = {}) {
  const api = useApiClient();
  return useQuery({ queryKey: queryKeys.graph(params), queryFn: () => api.getGraph(params) });
}

/**
 * Derinlik seçilmediyse parametre gönderilmez; platform kendi varsayılanını kullanır. Endpoint verilirse
 * analiz endpoint seviyesindedir ("METOT /yol").
 */
export function impactParamsFor(service: string, depth: number | undefined, endpoint?: string | null): ImpactParams {
  const params: ImpactParams = { service };
  if (endpoint) params.endpoint = endpoint;
  if (depth !== undefined) params.depth = depth;
  return params;
}

export function useImpact(params: ImpactParams | null) {
  const api = useApiClient();
  return useQuery({
    queryKey: queryKeys.impact(params ?? { service: '' }),
    queryFn: () => api.getImpact(params as ImpactParams),
    enabled: params !== null,
    // Derinlik veya endpoint değişirken aynı servisin önceki sonucu görünür kalır; servis değişince eski boyama
    // taşınmaz.
    placeholderData: (previous) => (previous && previous.service === params?.service ? previous : undefined),
  });
}

export function useServiceDetail(name: string | null) {
  const api = useApiClient();
  return useQuery({
    queryKey: queryKeys.serviceDetail(name ?? ''),
    queryFn: () => api.getServiceDetail(name as string),
    enabled: name !== null,
  });
}

/** Analiz parametreleri yalnızca platform yeniden başlayınca değişir; oturumda bir kez çekilir. */
export function useAnalysisConfig() {
  const api = useApiClient();
  return useQuery({ queryKey: queryKeys.config(), queryFn: () => api.getConfig(), staleTime: Infinity });
}

export function useCriticality() {
  const api = useApiClient();
  return useQuery({ queryKey: queryKeys.criticality(), queryFn: () => api.getCriticality() });
}

export function useCycles() {
  const api = useApiClient();
  return useQuery({ queryKey: queryKeys.cycles(), queryFn: () => api.getCycles() });
}

export function useTeams() {
  const api = useApiClient();
  return useQuery({ queryKey: queryKeys.teams(), queryFn: () => api.getTeams() });
}

// Tur sürerken bitişi çabuk görmek için sık, boştayken seyrek sorgulanır.
const STATUS_POLL_IDLE_MS = 15_000;
const STATUS_POLL_RUNNING_MS = 2_000;

export function useIngestStatus() {
  const api = useApiClient();
  return useQuery({
    queryKey: queryKeys.ingestStatus(),
    queryFn: () => api.getIngestStatus(),
    staleTime: 0,
    refetchInterval: (query) =>
      query.state.data?.state === 'RUNNING' ? STATUS_POLL_RUNNING_MS : STATUS_POLL_IDLE_MS,
  });
}

export function useRefreshIngest() {
  const api = useApiClient();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => api.refreshIngest(),
    // 409'da da tazelenir: tur sürüyorsa durum RUNNING'e döner ve düğme kilitlenir.
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.ingestStatus() }),
  });
}

/**
 * Her yeni toplama turundan sonra (lastRunAt değişti ya da graf hazır hâle geldi) harita, kritiklik,
 * döngüler, ekipler, etki ve servis detayı yeniden çekilir; böylece yeni tur (ör. bir kenarın kesinleşmesi) sayfa
 * yenilenmeden görünür.
 */
export function useRefetchOnNewIngestRun(status: IngestStatus | undefined) {
  const queryClient = useQueryClient();
  const previous = useRef<Pick<IngestStatus, 'lastRunAt' | 'graphReady'> | null>(null);

  useEffect(() => {
    if (!status) return;
    const before = previous.current;
    previous.current = { lastRunAt: status.lastRunAt, graphReady: status.graphReady };
    if (!before) return;
    if (before.lastRunAt !== status.lastRunAt || (!before.graphReady && status.graphReady)) {
      void queryClient.invalidateQueries({ queryKey: ['graph'] });
      void queryClient.invalidateQueries({ queryKey: queryKeys.criticality() });
      void queryClient.invalidateQueries({ queryKey: queryKeys.cycles() });
      void queryClient.invalidateQueries({ queryKey: queryKeys.teams() });
      void queryClient.invalidateQueries({ queryKey: ['impact'] });
      void queryClient.invalidateQueries({ queryKey: ['service'] });
    }
  }, [status, queryClient]);
}
