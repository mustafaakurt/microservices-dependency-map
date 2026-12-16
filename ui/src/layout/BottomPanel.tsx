import { CloseButton, Group, Paper, Switch, Tabs } from '@mantine/core';
import { useState } from 'react';
import type { Team } from '../api/types';
import { CriticalityArea } from './CriticalityArea';
import { TeamsArea } from './TeamsArea';

export const BOTTOM_PANEL_ID = 'alt-panel';

type PanelTab = 'criticality' | 'teams';

export interface BottomPanelProps {
  selected: string | null;
  onSelect: (service: string) => void;
  onClose: () => void;
  /** Haritada vurgulanan ekibin adı (Ekipler sekmesi). */
  highlightedTeam: string | null;
  onTeamToggle: (team: Team) => void;
}

/**
 * Haritanın altında açılan katlanabilir panel: kritiklik sıralaması ve tüm ekiplerin genel görünümü.
 * Sekmeye özgü denetimler (ör. ayrıntılı
 * sütunlar) tablo satırlarına yer kalsın diye sekme satırında durur.
 */
export function BottomPanel({ selected, onSelect, onClose, highlightedTeam, onTeamToggle }: BottomPanelProps) {
  const [tab, setTab] = useState<PanelTab>('criticality');
  const [showDetails, setShowDetails] = useState(false);

  return (
    <Paper id={BOTTOM_PANEL_ID} withBorder px="xs" pb="xs" h="100%">
      <Tabs
        value={tab}
        onChange={(value) => setTab((value as PanelTab | null) ?? 'criticality')}
        keepMounted={false}
        h="100%"
        style={{ display: 'flex', flexDirection: 'column' }}
      >
        <Group justify="space-between" wrap="nowrap" gap="sm">
          <Tabs.List style={{ flex: 1 }}>
            <Tabs.Tab value="criticality">Kritiklik</Tabs.Tab>
            <Tabs.Tab value="teams">Ekipler</Tabs.Tab>
          </Tabs.List>
          {tab === 'criticality' ? (
            <Switch
              size="sm"
              label="Ayrıntılı sütunlar"
              checked={showDetails}
              onChange={(event) => setShowDetails(event.currentTarget.checked)}
            />
          ) : null}
          <CloseButton aria-label="Alt paneli kapat" onClick={onClose} />
        </Group>
        <Tabs.Panel value="criticality" pt={4} style={{ flex: 1, minHeight: 0 }}>
          <CriticalityArea selected={selected} onSelect={onSelect} showDetails={showDetails} />
        </Tabs.Panel>
        <Tabs.Panel value="teams" pt={4} style={{ flex: 1, minHeight: 0 }}>
          <TeamsArea highlightedTeam={highlightedTeam} onTeamToggle={onTeamToggle} onSelect={onSelect} />
        </Tabs.Panel>
      </Tabs>
    </Paper>
  );
}
