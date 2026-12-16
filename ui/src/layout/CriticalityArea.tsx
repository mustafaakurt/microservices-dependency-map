import { Box } from '@mantine/core';
import { useCriticality, useCycles } from '../api/queries';
import { EmptyState, LoadingState } from '../components/AreaStates';
import { ErrorState } from '../components/ErrorState';
import { CriticalityTable } from '../components/criticality/CriticalityTable';

export interface CriticalityAreaProps {
  selected: string | null;
  onSelect: (service: string) => void;
  showDetails?: boolean;
}

export function CriticalityArea({ selected, onSelect, showDetails }: CriticalityAreaProps) {
  const criticality = useCriticality();
  // Döngü listesi yalnızca rozet ipucunu zenginleştirir; alınamazsa tablo yine gösterilir.
  const cycles = useCycles();

  let body;
  if (criticality.isPending) {
    body = <LoadingState label="Kritiklik sıralaması yükleniyor" />;
  } else if (criticality.isError) {
    body = <ErrorState error={criticality.error} title="Kritiklik sıralaması alınamadı" />;
  } else if (criticality.data.length === 0) {
    body = <EmptyState>Sıralanacak servis yok.</EmptyState>;
  } else {
    body = (
      <CriticalityTable
        rows={criticality.data}
        cycles={cycles.data}
        selected={selected}
        onSelect={onSelect}
        showDetails={showDetails}
      />
    );
  }

  return (
    <Box component="section" aria-label="Kritiklik tablosu" h="100%">
      {body}
    </Box>
  );
}
