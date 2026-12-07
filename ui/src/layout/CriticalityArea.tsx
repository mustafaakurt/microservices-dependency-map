import { Paper, Title } from '@mantine/core';
import { useCriticality } from '../api/queries';
import { EmptyState, LoadingState } from '../components/AreaStates';
import { ErrorState } from '../components/ErrorState';

export function CriticalityArea() {
  const criticality = useCriticality();

  let body;
  if (criticality.isPending) {
    body = <LoadingState label="Kritiklik sıralaması yükleniyor" />;
  } else if (criticality.isError) {
    body = <ErrorState error={criticality.error} title="Kritiklik sıralaması alınamadı" />;
  } else if (criticality.data.length === 0) {
    body = <EmptyState>Sıralanacak servis yok.</EmptyState>;
  } else {
    body = (
      <EmptyState>
        <span data-testid="criticality-summary">{criticality.data.length} servis sıralandı.</span> Tablo bu
        alanda gösterilecek.
      </EmptyState>
    );
  }

  return (
    <Paper component="section" aria-label="Kritiklik tablosu" withBorder p="md" h="100%">
      <Title order={2} size="h5" mb="sm">
        Kritiklik sıralaması
      </Title>
      {body}
    </Paper>
  );
}
