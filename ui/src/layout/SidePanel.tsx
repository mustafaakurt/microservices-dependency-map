import {
  Alert,
  Badge,
  Box,
  CloseButton,
  Group,
  List,
  Loader,
  NativeSelect,
  Paper,
  ScrollArea,
  Stack,
  Table,
  Text,
  Title,
} from '@mantine/core';
import type { ReactNode } from 'react';
import { impactParamsFor, useAnalysisConfig, useImpact, useServiceDetail } from '../api/queries';
import type { ImpactResponse, ImpactedService } from '../api/types';
import { EmptyState, LoadingState } from '../components/AreaStates';
import { ErrorState } from '../components/ErrorState';
import { impactRoleOf } from '../components/map/impactHighlight';
import { riskLevelBadges, semantics } from '../theme/semantics';

export interface SidePanelProps {
  /** Seçili servis; null ise panel seçim bekler. */
  service: string | null;
  /** Kullanıcının seçtiği derinlik; verilmezse platformun varsayılanı kullanılır. */
  depth?: number;
  onDepthChange: (depth: number) => void;
  onClear: () => void;
}

const score = new Intl.NumberFormat('tr-TR', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
const raw = new Intl.NumberFormat('tr-TR', { minimumFractionDigits: 3, maximumFractionDigits: 3 });

const ROLE_ORDER = { direct: 0, indirect: 1, potential: 2 } as const;

function byRoleThenDistance(a: ImpactedService, b: ImpactedService): number {
  return (
    ROLE_ORDER[impactRoleOf(a)] - ROLE_ORDER[impactRoleOf(b)] ||
    a.distance - b.distance ||
    a.service.localeCompare(b.service)
  );
}

function Section({ label, children }: { label: string; children: ReactNode }) {
  return (
    <Box component="section" aria-label={label}>
      <Title order={3} size="h6" mb={6}>
        {label}
      </Title>
      {children}
    </Box>
  );
}

function ServiceHeader({ service, onClear }: { service: string; onClear: () => void }) {
  const detail = useServiceDetail(service);
  return (
    <Stack gap={6} role="group" aria-label="Servis bilgisi">
      <Group justify="space-between" wrap="nowrap">
        <Title order={3} size="h4" style={{ wordBreak: 'break-word' }}>
          {service}
        </Title>
        <CloseButton aria-label="Seçimi kaldır" title="Seçimi kaldır (Esc)" onClick={onClear} />
      </Group>
      {detail.isPending ? (
        <Text size="sm" c="dimmed" role="status">
          Servis bilgisi yükleniyor
        </Text>
      ) : detail.isError ? (
        <ErrorState error={detail.error} title="Servis bilgisi alınamadı" />
      ) : (
        <Group gap="xs">
          <Text size="sm">{detail.data.team}</Text>
          <Text size="sm" c="dimmed">
            {detail.data.contact}
          </Text>
          <Badge variant="outline" color="gray">
            Tier {detail.data.tier}
          </Badge>
          {detail.data.external ? (
            <Badge variant="outline" color="gray">
              Dış sistem
            </Badge>
          ) : null}
        </Group>
      )}
    </Stack>
  );
}

function DepthControl({ impact, depth, refreshing, onDepthChange }: {
  impact: ImpactResponse;
  depth: number | undefined;
  refreshing: boolean;
  onDepthChange: (depth: number) => void;
}) {
  const config = useAnalysisConfig();
  const current = depth ?? impact.depth;
  const spinner = refreshing ? <Loader size="xs" aria-label="Etki yenileniyor" /> : null;

  // Üst sınır yalnızca platformun ayarından gelir; ayar alınamazsa seçenek uydurulmaz.
  if (!config.data) {
    return (
      <Group gap="xs">
        <Text size="sm">Derinlik: {current}</Text>
        {spinner}
      </Group>
    );
  }
  const options = Array.from({ length: config.data.analysis.maxDepth }, (_, i) => String(i + 1));
  return (
    <Group gap="xs" align="flex-end">
      <NativeSelect
        label="Derinlik"
        size="xs"
        w={90}
        data={options}
        value={String(current)}
        onChange={(event) => onDepthChange(Number(event.currentTarget.value))}
      />
      {spinner}
    </Group>
  );
}

function ImpactReport({ impact, depth, refreshing, onDepthChange }: {
  impact: ImpactResponse;
  depth: number | undefined;
  refreshing: boolean;
  onDepthChange: (depth: number) => void;
}) {
  const { summary } = impact;
  const level = riskLevelBadges[summary.riskLevel];
  const impacted = [...impact.impacted].sort(byRoleThenDistance);

  return (
    <Stack gap="md">
      <Section label="Etki özeti">
        <Stack gap="xs">
          <Group gap="xs">
            <Badge color={level.mantineColor} variant="filled" size="lg">
              {level.text}
            </Badge>
            <Text size="sm">
              Risk skoru <strong>{score.format(summary.riskScore)}</strong> / 100
            </Text>
          </Group>
          <Text size="sm">
            {summary.certainCount} kesin, {summary.potentialCount} potansiyel etkilenen servis;{' '}
            {summary.impactedTeams} ekip
          </Text>
          {summary.spofCandidate || summary.inCycle || summary.truncated ? (
            <Group gap={6}>
              {summary.spofCandidate ? (
                <Badge color={semantics.spof.badge.mantineColor} variant="light" title={semantics.spof.description}>
                  {semantics.spof.badge.text}
                </Badge>
              ) : null}
              {summary.inCycle ? (
                <Badge color={semantics.cycle.badge.mantineColor} variant="light" title={semantics.cycle.description}>
                  {semantics.cycle.badge.text}
                </Badge>
              ) : null}
              {summary.truncated ? (
                <Badge color="gray" variant="light" title="Etki zinciri seçilen derinlikte kesildi">
                  Derinlik sınırına ulaşıldı
                </Badge>
              ) : null}
            </Group>
          ) : null}
          <DepthControl impact={impact} depth={depth} refreshing={refreshing} onDepthChange={onDepthChange} />
        </Stack>
      </Section>

      {impact.warnings.length > 0 ? (
        <Box component="section" aria-label="Uyarılar">
          <Alert color="yellow" variant="light" title="Veri kalitesi uyarıları">
            <List size="sm" spacing={2}>
              {impact.warnings.map((warning) => (
                <List.Item key={warning}>{warning}</List.Item>
              ))}
            </List>
          </Alert>
        </Box>
      ) : null}

      <Section label="Etkilenen servisler">
        {impacted.length === 0 ? (
          <Text size="sm" c="dimmed">
            Bu servise bağımlı servis yok.
          </Text>
        ) : (
          <List listStyleType="none" spacing={4} size="sm">
            {impacted.map((row) => {
              const badge = semantics[impactRoleOf(row)].badge;
              return (
                <List.Item key={row.service} title={`Yol: ${row.path.join(' → ')}`}>
                  <Group gap={6} wrap="nowrap">
                    <Badge color={badge.mantineColor} variant="light" w={108} style={{ flexShrink: 0 }}>
                      {badge.text}
                    </Badge>
                    <Text size="sm" fw={500}>
                      {row.service}
                    </Text>
                    <Text size="xs" c="dimmed">
                      mesafe {row.distance}, güç {row.strength}
                    </Text>
                  </Group>
                </List.Item>
              );
            })}
          </List>
        )}
      </Section>

      {impact.teams.length > 0 ? (
        <Section label="Etkilenen ekipler">
          <Table fz="sm" verticalSpacing={4} horizontalSpacing="xs">
            <Table.Thead>
              <Table.Tr>
                <Table.Th>Ekip</Table.Th>
                <Table.Th>İletişim</Table.Th>
                <Table.Th>Servisler</Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {impact.teams.map((team) => (
                <Table.Tr key={team.team}>
                  <Table.Td>{team.team}</Table.Td>
                  <Table.Td>{team.contact}</Table.Td>
                  <Table.Td>{team.services.join(', ')}</Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Section>
      ) : null}

      <Section label="Risk açıklaması">
        <Table fz="sm" verticalSpacing={4} horizontalSpacing="xs">
          <Table.Thead>
            <Table.Tr>
              <Table.Th>Faktör</Table.Th>
              <Table.Th ta="right">Ham</Table.Th>
              <Table.Th ta="right">Ağırlık</Table.Th>
              <Table.Th ta="right">Puan</Table.Th>
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {impact.riskBreakdown.map((f) => (
              <Table.Tr key={f.factor}>
                <Table.Td>{f.name}</Table.Td>
                <Table.Td ta="right">{raw.format(f.raw)}</Table.Td>
                <Table.Td ta="right">{f.weight}</Table.Td>
                <Table.Td ta="right">{score.format(f.points)}</Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
        <Text size="xs" c="dimmed" mt={4}>
          Puan = ham değer × ağırlık; toplam risk skorunu verir.
        </Text>
      </Section>
    </Stack>
  );
}

function SelectedService({ service, depth, onDepthChange, onClear }: SidePanelProps & { service: string }) {
  const impact = useImpact(impactParamsFor(service, depth));

  let body;
  if (impact.isPending) {
    body = <LoadingState label="Etki analizi yükleniyor" />;
  } else if (impact.isError) {
    body = <ErrorState error={impact.error} title="Etki analizi alınamadı" />;
  } else {
    body = (
      <ImpactReport
        impact={impact.data}
        depth={depth}
        refreshing={impact.isPlaceholderData}
        onDepthChange={onDepthChange}
      />
    );
  }

  return (
    <Stack gap="md">
      <ServiceHeader service={service} onClear={onClear} />
      {body}
    </Stack>
  );
}

export function SidePanel(props: SidePanelProps) {
  return (
    <Paper
      component="aside"
      aria-label="Servis ayrıntıları"
      withBorder
      p="md"
      h="100%"
      style={{ display: 'flex', flexDirection: 'column' }}
    >
      <Title order={2} size="h5" mb="sm">
        Servis ayrıntıları
      </Title>
      {props.service === null ? (
        <EmptyState>Etki analizini görmek için haritadan veya tablodan bir servis seçin.</EmptyState>
      ) : (
        <ScrollArea style={{ flex: 1, minHeight: 0 }} offsetScrollbars>
          <SelectedService {...props} service={props.service} />
        </ScrollArea>
      )}
    </Paper>
  );
}
