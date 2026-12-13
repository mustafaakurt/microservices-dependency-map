import { createContext, useContext } from 'react';
import type { ReactNode } from 'react';
import { api } from './client';
import type { ApiClient } from './client';

// Bileşenler istemciyi bağlamdan alır; testler gerçek HTTP istemcisini sahte fetch ile verebilir.
const ApiClientContext = createContext<ApiClient>(api);

export function ApiClientProvider({ client, children }: { client: ApiClient; children: ReactNode }) {
  return <ApiClientContext.Provider value={client}>{children}</ApiClientContext.Provider>;
}

export function useApiClient(): ApiClient {
  return useContext(ApiClientContext);
}
