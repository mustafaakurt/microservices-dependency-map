import { Group, Paper, Stack, Text, Title } from '@mantine/core';
import { useGraph } from '../api/queries';
import { EmptyState, LoadingState } from '../components/AreaStates';
import { ErrorState } from '../components/ErrorState';
import { DependencyMap } from '../components/map/DependencyMap';

export interface MapAreaProps {
  onServiceSelect?: (serviceId: string) => void;
}

export function MapArea({ onServiceSelect }: MapAreaProps) {
  const graph = useGraph();

  let body;
  if (graph.isPending) {
    body = <LoadingState label="Harita verisi yükleniyor" />;
  } else if (graph.isError) {
    body = <ErrorState error={graph.error} title="Harita verisi alınamadı" />;
  } else if (graph.data.nodes.length === 0) {
    body = <EmptyState>Grafta henüz servis yok. Veri toplama çalıştırıldı mı?</EmptyState>;
  } else {
    body = <DependencyMap graph={graph.data} onNodeSelect={onServiceSelect} />;
  }

  return (
    <Paper component="section" aria-label="Bağımlılık haritası" withBorder p="md" h="100%">
      <Stack h="100%" gap="sm">
        <Group justify="space-between">
          <Title order={2} size="h5">
            Bağımlılık haritası
          </Title>
          {graph.data && (
            <Text size="sm" c="dimmed" data-testid="graph-summary">
              {graph.data.nodes.length} servis, {graph.data.edges.length} bağımlılık
            </Text>
          )}
        </Group>
        <div style={{ flex: 1, minHeight: 0 }}>{body}</div>
      </Stack>
    </Paper>
  );
}
