import { AppShell, Badge, Box, Group, Title } from '@mantine/core';
import { useCallback, useEffect, useState } from 'react';
import { useApiClient } from './api/ApiClientContext';
import { impactParamsFor, useImpact } from './api/queries';
import { IngestStatusIndicator } from './components/IngestStatusIndicator';
import { ColorSchemeToggle } from './layout/ColorSchemeToggle';
import { MapArea } from './layout/MapArea';
import { SidePanel } from './layout/SidePanel';

const SIDE_PANEL_WIDTH = 400;

export function App() {
  const { mode } = useApiClient();
  const [selected, setSelected] = useState<string | null>(null);
  // Derinlik servisler arasında korunur; seçilmediyse platform varsayılanı kullanılır.
  const [depth, setDepth] = useState<number | undefined>(undefined);
  const clearSelection = useCallback(() => setSelected(null), []);

  // Yan panel aynı sorguyu kullanır; TanStack Query önbelleği sayesinde istek bir kez gider.
  const impact = useImpact(selected === null ? null : impactParamsFor(selected, depth));
  const mapImpact = impact.data && impact.data.service === selected ? impact.data : null;

  useEffect(() => {
    if (selected === null) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !event.defaultPrevented) clearSelection();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [selected, clearSelection]);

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
            <ColorSchemeToggle />
          </Group>
        </Group>
      </AppShell.Header>

      <AppShell.Main>
        {/* Açılışta yalnızca harita tam genişliktedir. Servis seçilince ayrıntı paneli sağda açılır ve
            haritayı kapatmadan daraltır; harita ResizeObserver ile yeniden sığar. Kritiklik tablosu F4'te gelir. */}
        <Box
          style={{
            display: 'grid',
            gap: 'var(--mantine-spacing-md)',
            gridTemplateColumns: selected === null ? 'minmax(0, 1fr)' : `minmax(0, 1fr) ${SIDE_PANEL_WIDTH}px`,
            height: 'calc(100dvh - 56px - 2 * var(--mantine-spacing-md))',
            minHeight: 480,
          }}
        >
          <Box style={{ minHeight: 0, minWidth: 0 }}>
            <MapArea impact={mapImpact} onServiceSelect={setSelected} onClearSelection={clearSelection} />
          </Box>
          {selected !== null ? (
            <Box style={{ minHeight: 0 }}>
              <SidePanel service={selected} depth={depth} onDepthChange={setDepth} onClear={clearSelection} />
            </Box>
          ) : null}
        </Box>
      </AppShell.Main>
    </AppShell>
  );
}
