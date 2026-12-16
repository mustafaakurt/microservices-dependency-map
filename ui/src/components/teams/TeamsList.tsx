import { Anchor, Group, ScrollArea, Table, Text } from '@mantine/core';
import type { KeyboardEvent } from 'react';
import type { CriticalityRow, Team } from '../../api/types';
import { RiskLevelBadge } from '../RiskLevelBadge';
import { teamMaxRiskLevel } from './teamRisk';

export interface TeamsListProps {
  teams: readonly Team[];
  /** Ekiplerin en yüksek riskini hesaplamak için; alınamadıysa risk "bilinmiyor" gösterilir. */
  criticality: readonly CriticalityRow[] | undefined;
  /** Haritada vurgulanan ekibin adı. */
  highlightedTeam: string | null;
  onTeamToggle: (team: Team) => void;
  onSelect: (service: string) => void;
}

/**
 * Tüm ekiplerin genel görünümü. Satır ekip vurgusunu açıp kapatır; servis adları ayrı düğmedir ve
 * servisi seçer (kritiklik tablosundaki satır davranışıyla aynı). Olay satıra kabarmaz, yoksa servis
 * seçerken ekip vurgusu da açılırdı.
 */
export function TeamsList({ teams, criticality, highlightedTeam, onTeamToggle, onSelect }: TeamsListProps) {
  const onRowKeyDown = (event: KeyboardEvent<HTMLTableRowElement>, team: Team) => {
    if (event.target !== event.currentTarget) return;
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      onTeamToggle(team);
    }
  };

  return (
    <ScrollArea h="100%" type="auto" offsetScrollbars>
      <Table stickyHeader highlightOnHover verticalSpacing={4} aria-label="Ekipler ve servisleri">
        <Table.Thead>
          <Table.Tr>
            <Table.Th>Ekip</Table.Th>
            <Table.Th>İletişim</Table.Th>
            <Table.Th>Domain</Table.Th>
            <Table.Th>Servisler</Table.Th>
            <Table.Th>En yüksek risk</Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {teams.map((team) => {
            const isHighlighted = team.team === highlightedTeam;
            const risk = teamMaxRiskLevel(team.services, criticality);
            return (
              <Table.Tr
                key={`${team.team}\u0000${team.contact}`}
                data-team={team.team}
                tabIndex={0}
                aria-selected={isHighlighted}
                title={isHighlighted ? 'Vurguyu kaldırmak için tekrar tıklayın' : 'Ekibin servislerini haritada vurgula'}
                onClick={() => onTeamToggle(team)}
                onKeyDown={(event) => onRowKeyDown(event, team)}
                style={{
                  cursor: 'pointer',
                  // Vurgu yalnızca renkle değil, sol kenardaki çizgiyle de belirtilir.
                  backgroundColor: isHighlighted ? 'var(--mantine-primary-color-light)' : undefined,
                  boxShadow: isHighlighted ? 'inset 4px 0 0 var(--mantine-primary-color-filled)' : undefined,
                }}
              >
                <Table.Td style={{ whiteSpace: 'nowrap' }}>
                  <Text size="sm" fw={600}>
                    {team.team}
                  </Text>
                </Table.Td>
                <Table.Td style={{ whiteSpace: 'nowrap' }}>{team.contact}</Table.Td>
                <Table.Td>{team.domains.join(', ')}</Table.Td>
                <Table.Td>
                  <Group gap="xs" wrap="wrap">
                    {team.services.map((service) => (
                      <Anchor
                        key={service}
                        component="button"
                        type="button"
                        size="sm"
                        aria-label={`${service} servisini seç`}
                        onClick={(event) => {
                          event.stopPropagation();
                          onSelect(service);
                        }}
                        onKeyDown={(event) => event.stopPropagation()}
                      >
                        {service}
                      </Anchor>
                    ))}
                  </Group>
                </Table.Td>
                <Table.Td>
                  {risk ? (
                    <RiskLevelBadge level={risk} size="sm" />
                  ) : (
                    <Text size="sm" c="dimmed" aria-label="Risk bilinmiyor">
                      —
                    </Text>
                  )}
                </Table.Td>
              </Table.Tr>
            );
          })}
        </Table.Tbody>
      </Table>
    </ScrollArea>
  );
}
