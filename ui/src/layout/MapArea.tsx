import { Paper, Text, Title } from '@mantine/core';
import { useGraph } from '../api/queries';
import { EmptyState, LoadingState } from '../components/AreaStates';
import { ErrorState } from '../components/ErrorState';

export function MapArea() {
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
      <EmptyState>
        <Text component="span" fw={600} data-testid="graph-summary">
          {graph.data.nodes.length} servis, {graph.data.edges.length} bağımlılık
        </Text>
        <br />
        Harita bu alanda çizilecek.
      </EmptyState>
    );
  }

  return (
    <Paper component="section" aria-label="Bağımlılık haritası" withBorder p="md" h="100%">
      <Title order={2} size="h5" mb="sm">
        Bağımlılık haritası
      </Title>
      {body}
    </Paper>
  );
}
