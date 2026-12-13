import { AppShell, Badge, Box, Group, Title } from '@mantine/core';
import { useApiClient } from './api/ApiClientContext';
import { IngestStatusIndicator } from './components/IngestStatusIndicator';
import { SemanticLegend } from './components/SemanticLegend';
import { ColorSchemeToggle } from './layout/ColorSchemeToggle';
import { CriticalityArea } from './layout/CriticalityArea';
import { MapArea } from './layout/MapArea';
import { SidePanel } from './layout/SidePanel';

export function App() {
  const { mode } = useApiClient();
  return (
    <AppShell header={{ height: 56 }} padding="md">
      <AppShell.Header>
        <Group h="100%" px="md" justify="space-between" wrap="nowrap">
          <Group gap="sm" wrap="nowrap">
            <Title order={1} size="h4">
              Servis Bağımlılık Haritası
            </Title>
            {mode === 'mock' ? (
              <Badge variant="outline" color="gray" title="Örnek yanıtlar: docs/api-examples/">
                Mock veri
              </Badge>
            ) : null}
          </Group>
          <Group gap="md" wrap="nowrap">
            <IngestStatusIndicator />
            <Box visibleFrom="md">
              <SemanticLegend />
            </Box>
            <ColorSchemeToggle />
          </Group>
        </Group>
      </AppShell.Header>

      <AppShell.Main>
        <Box
          style={{
            display: 'grid',
            gap: 'var(--mantine-spacing-md)',
            gridTemplateColumns: 'minmax(0, 1fr) 360px',
            gridTemplateRows: 'minmax(420px, 3fr) minmax(220px, 2fr)',
            gridTemplateAreas: '"map side" "table side"',
            height: 'calc(100dvh - 56px - 2 * var(--mantine-spacing-md))',
          }}
        >
          <Box style={{ gridArea: 'map', minHeight: 0 }}>
            <MapArea />
          </Box>
          <Box style={{ gridArea: 'side', minHeight: 0 }}>
            <SidePanel />
          </Box>
          <Box style={{ gridArea: 'table', minHeight: 0 }}>
            <CriticalityArea />
          </Box>
        </Box>
      </AppShell.Main>
    </AppShell>
  );
}
