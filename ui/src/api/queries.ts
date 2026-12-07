import { QueryClient, useQuery } from '@tanstack/react-query';
import { api } from './client';
import { ApiRequestError } from './errors';
import type { GraphParams, ImpactParams } from './types';

export const queryKeys = {
  graph: (params: GraphParams) => ['graph', params] as const,
  impact: (params: ImpactParams) => ['impact', params] as const,
  criticality: () => ['criticality'] as const,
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
  return useQuery({ queryKey: queryKeys.graph(params), queryFn: () => api.getGraph(params) });
}

export function useImpact(params: ImpactParams | null) {
  return useQuery({
    queryKey: queryKeys.impact(params ?? { service: '' }),
    queryFn: () => api.getImpact(params as ImpactParams),
    enabled: params !== null,
  });
}

export function useCriticality() {
  return useQuery({ queryKey: queryKeys.criticality(), queryFn: () => api.getCriticality() });
}
