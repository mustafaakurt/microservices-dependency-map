import { AppShell, Badge, Box, Group, Title } from '@mantine/core';
import { useSessionStorage } from '@mantine/hooks';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { useApiClient } from './api/ApiClientContext';
import { impactParamsFor, useImpact } from './api/queries';
import type { Team } from './api/types';
import { IngestStatusIndicator } from './components/IngestStatusIndicator';
import { BOTTOM_PANEL_ID, BottomPanel } from './layout/BottomPanel';
import { ColorSchemeToggle } from './layout/ColorSchemeToggle';
import { MapArea } from './layout/MapArea';
import { SidePanel } from './layout/SidePanel';

const SIDE_PANEL_WIDTH = 400;

export function App() {
  const { mode } = useApiClient();
  // Endpoint seviyesi etki seçili servise aittir; servis değişince ya da seçim kalkınca birlikte sıfırlanır.
  const [selection, setSelection] = useState<{ service: string; endpoint: string | null } | null>(null);
  const selected = selection?.service ?? null;
  const endpoint = selection?.endpoint ?? null;
  // Haritanın üçüncü durumu: Ekipler sekmesinden seçilen ekibin servisleri vurgulanır. Servis seçimi
  // (etki modu) ile birlikte olamaz; biri açılınca diğeri kapanır.
  const [highlightedTeam, setHighlightedTeam] = useState<Team | null>(null);
  // Derinlik servisler arasında korunur; seçilmediyse platform varsayılanı kullanılır.
  const [depth, setDepth] = useState<number | undefined>(undefined);
  const selectService = useCallback((service: string) => {
    setHighlightedTeam(null);
    setSelection((current) => (current?.service === service ? current : { service, endpoint: null }));
  }, []);
  const setEndpoint = useCallback((next: string | null) => {
    setSelection((current) => (current ? { ...current, endpoint: next } : current));
  }, []);
  const clearSelection = useCallback(() => setSelection(null), []);
  const toggleTeam = useCallback((team: Team) => {
    setSelection(null);
    setHighlightedTeam((current) => (current?.team === team.team && current.contact === team.contact ? null : team));
  }, []);
  const teamHighlight = useMemo(
    () => (highlightedTeam ? { team: highlightedTeam.team, services: new Set(highlightedTeam.services) } : null),
    [highlightedTeam],
  );
  // Alt panel (kritiklik tablosu) açık/kapalı durumu sekme oturumu boyunca korunur.
  const [bottomOpen, setBottomOpen] = useSessionStorage<boolean>({
    key: 'depmap.bottomPanelOpen',
    defaultValue: false,
    getInitialValueInEffect: false,
  });

  // Ekip vurgusu Ekipler sekmesine bağlıdır; panel kapanınca görünmeyen bir vurgu haritada kalmaz.
  const closeBottomPanel = useCallback(() => {
    setBottomOpen(false);
    setHighlightedTeam(null);
  }, [setBottomOpen]);
  const toggleBottomPanel = useCallback(() => {
    if (bottomOpen) closeBottomPanel();
    else setBottomOpen(true);
  }, [bottomOpen, closeBottomPanel, setBottomOpen]);

  // Yan panel aynı sorguyu kullanır; TanStack Query önbelleği sayesinde istek bir kez gider.
  const impact = useImpact(selected === null ? null : impactParamsFor(selected, depth, endpoint));
  const mapImpact = impact.data && impact.data.service === selected ? impact.data : null;

  useEffect(() => {
    if (selected === null && highlightedTeam === null) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !event.defaultPrevented) {
        clearSelection();
        setHighlightedTeam(null);
      }
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [selected, highlightedTeam, clearSelection]);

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
        {/* Açılışta yalnızca harita tam genişliktedir. Servis seçilince ayrıntı paneli sağda açılır, kritiklik
            tablosu açılınca haritanın altına yerleşir; ikisi de haritayı kapatmadan daraltır ve harita
            ResizeObserver ile yeniden sığar. Yan panel iki satırı da kaplar. */}
        <Box
          style={{
            display: 'grid',
            gap: 'var(--mantine-spacing-md)',
            gridTemplateColumns: selected === null ? 'minmax(0, 1fr)' : `minmax(0, 1fr) ${SIDE_PANEL_WIDTH}px`,
            gridTemplateRows: bottomOpen ? 'minmax(0, 1fr) minmax(0, 1fr)' : 'minmax(0, 1fr)',
            height: 'calc(100dvh - 56px - 2 * var(--mantine-spacing-md))',
            minHeight: 480,
          }}
        >
          <Box style={{ minHeight: 0, minWidth: 0, gridColumn: 1, gridRow: 1 }}>
            <MapArea
              impact={mapImpact}
              onServiceSelect={selectService}
              onClearSelection={clearSelection}
              tablePanel={{ open: bottomOpen, controls: BOTTOM_PANEL_ID, onToggle: toggleBottomPanel }}
              teamHighlight={teamHighlight}
            />
          </Box>
          {bottomOpen ? (
            <Box style={{ minHeight: 0, minWidth: 0, gridColumn: 1, gridRow: 2 }}>
              <BottomPanel
                selected={selected}
                onSelect={selectService}
                onClose={closeBottomPanel}
                highlightedTeam={highlightedTeam?.team ?? null}
                onTeamToggle={toggleTeam}
              />
            </Box>
          ) : null}
          {selected !== null ? (
            <Box style={{ minHeight: 0, gridColumn: 2, gridRow: '1 / -1' }}>
              <SidePanel
                service={selected}
                depth={depth}
                onDepthChange={setDepth}
                onClear={clearSelection}
                endpoint={endpoint}
                onEndpointChange={setEndpoint}
              />
            </Box>
          ) : null}
        </Box>
      </AppShell.Main>
    </AppShell>
  );
}
