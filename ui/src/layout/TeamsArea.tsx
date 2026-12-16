import { Box } from '@mantine/core';
import { useCriticality, useTeams } from '../api/queries';
import type { Team } from '../api/types';
import { EmptyState, LoadingState } from '../components/AreaStates';
import { ErrorState } from '../components/ErrorState';
import { TeamsList } from '../components/teams/TeamsList';

export interface TeamsAreaProps {
  highlightedTeam: string | null;
  onTeamToggle: (team: Team) => void;
  onSelect: (service: string) => void;
}

export function TeamsArea({ highlightedTeam, onTeamToggle, onSelect }: TeamsAreaProps) {
  const teams = useTeams();
  // Kritiklik yalnızca ekip risk rozetini besler; alınamazsa ekipler yine listelenir.
  const criticality = useCriticality();

  let body;
  if (teams.isPending) {
    body = <LoadingState label="Ekipler yükleniyor" />;
  } else if (teams.isError) {
    body = <ErrorState error={teams.error} title="Ekipler alınamadı" />;
  } else if (teams.data.length === 0) {
    body = <EmptyState>Katalogda ekip yok.</EmptyState>;
  } else {
    body = (
      <TeamsList
        teams={teams.data}
        criticality={criticality.data}
        highlightedTeam={highlightedTeam}
        onTeamToggle={onTeamToggle}
        onSelect={onSelect}
      />
    );
  }

  return (
    <Box component="section" aria-label="Ekipler" h="100%">
      {body}
    </Box>
  );
}
