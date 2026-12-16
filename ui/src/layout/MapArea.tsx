import { Button, Group, Paper, Stack, Text, Title } from '@mantine/core';
import { useGraph } from '../api/queries';
import type { ImpactResponse } from '../api/types';
import { EmptyState, LoadingState } from '../components/AreaStates';
import { ErrorState } from '../components/ErrorState';
import { MapLegend } from '../components/MapLegend';
import { DependencyMap } from '../components/map/DependencyMap';

export interface MapAreaProps {
  /** Seçili servisin etki analizi; varsa harita ve lejant etki modundadır. */
  impact?: ImpactResponse | null;
  onServiceSelect?: (serviceId: string) => void;
  onClearSelection?: () => void;
  /** Verilirse başlıkta kritiklik tablosunu açıp kapatan düğme gösterilir. */
  tablePanel?: { open: boolean; controls: string; onToggle: () => void };
}

export function MapArea({ impact = null, onServiceSelect, onClearSelection, tablePanel }: MapAreaProps) {
  const graph = useGraph();

  let body;
  if (graph.isPending) {
    body = <LoadingState label="Harita verisi yükleniyor" />;
  } else if (graph.isError) {
    body = <ErrorState error={graph.error} title="Harita verisi alınamadı" />;
  } else if (graph.data.nodes.length === 0) {
    body = <EmptyState>Grafta henüz servis yok. Veri toplama çalıştırıldı mı?</EmptyState>;
  } else {
    body = (
      <DependencyMap
        graph={graph.data}
        impact={impact}
        onNodeSelect={onServiceSelect}
        onBackgroundSelect={onClearSelection}
      />
    );
  }

  return (
    <Paper component="section" aria-label="Bağımlılık haritası" withBorder p="md" h="100%">
      <Stack h="100%" gap="xs">
        <Group justify="space-between" align="flex-start" wrap="nowrap">
          <Title order={2} size="h5" style={{ whiteSpace: 'nowrap' }}>
            Bağımlılık haritası
          </Title>
          <Group gap="sm" wrap="nowrap">
            {graph.data && (
              <Text size="sm" c="dimmed" data-testid="graph-summary" style={{ whiteSpace: 'nowrap' }}>
                {graph.data.nodes.length} servis, {graph.data.edges.length} bağımlılık
              </Text>
            )}
            {tablePanel ? (
              <Button
                size="xs"
                variant={tablePanel.open ? 'filled' : 'default'}
                aria-expanded={tablePanel.open}
                aria-controls={tablePanel.controls}
                onClick={tablePanel.onToggle}
              >
                Kritiklik tablosu
              </Button>
            ) : null}
          </Group>
        </Group>
        {graph.data && graph.data.nodes.length > 0 ? <MapLegend mode={impact ? 'impact' : 'risk'} /> : null}
        <div style={{ flex: 1, minHeight: 0 }}>{body}</div>
      </Stack>
    </Paper>
  );
}
