import { Paper, Title } from '@mantine/core';
import { EmptyState } from '../components/AreaStates';

export function SidePanel() {
  return (
    <Paper component="aside" aria-label="Servis ayrıntıları" withBorder p="md" h="100%">
      <Title order={2} size="h5" mb="sm">
        Servis ayrıntıları
      </Title>
      <EmptyState>Etki analizini görmek için haritadan veya tablodan bir servis seçin.</EmptyState>
    </Paper>
  );
}
