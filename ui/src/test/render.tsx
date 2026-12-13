import { MantineProvider } from '@mantine/core';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render } from '@testing-library/react';
import type { ReactElement } from 'react';
import { ApiClientProvider } from '../api/ApiClientContext';
import type { ApiClient } from '../api/client';
import { createMockClient } from '../api/mock';
import { theme } from '../theme/theme';

interface RenderOptions {
  /** Verilmezse docs/api-examples/ örneklerini dönen mock istemci kullanılır. */
  client?: ApiClient;
}

export function renderWithProviders(ui: ReactElement, { client = createMockClient() }: RenderOptions = {}) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const result = render(
    <MantineProvider theme={theme}>
      <QueryClientProvider client={queryClient}>
        <ApiClientProvider client={client}>{ui}</ApiClientProvider>
      </QueryClientProvider>
    </MantineProvider>,
  );
  return { ...result, queryClient };
}
