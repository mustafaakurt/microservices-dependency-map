import {
  Accordion,
  Alert,
  Badge,
  Box,
  Button,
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
  UnstyledButton,
} from '@mantine/core';
import { useSessionStorage } from '@mantine/hooks';
import { Fragment } from 'react';
import type { ReactNode } from 'react';
import { impactParamsFor, useAnalysisConfig, useImpact, useServiceDetail } from '../api/queries';
import type { ImpactResponse, ImpactedService, ServiceEndpoint } from '../api/types';
import { LoadingState } from '../components/AreaStates';
import { ErrorState } from '../components/ErrorState';
import { impactRoleOf } from '../components/map/impactHighlight';
import { RiskLevelBadge } from '../components/RiskLevelBadge';
import { semantics } from '../theme/semantics';

export interface SidePanelProps {
  /** Seçili servis; panel yalnızca bir servis seçiliyken açılır. */
  service: string;
  /** Kullanıcının seçtiği derinlik; verilmezse platformun varsayılanı kullanılır. */
  depth?: number;
  onDepthChange: (depth: number) => void;
  onClear: () => void;
  /** Seçili endpoint ("METOT /yol"); verilirse etki endpoint seviyesindedir. */
  endpoint?: string | null;
  /** Endpoint seçimi değişince; null servis seviyesine dönüştür. */
  onEndpointChange?: (endpoint: string | null) => void;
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

type ServiceDetailQuery = ReturnType<typeof useServiceDetail>;

function ServiceHeader({ service, detail, endpoint, onClear, onEndpointChange }: {
  service: string;
  detail: ServiceDetailQuery;
  endpoint: string | null;
  onClear: () => void;
  onEndpointChange?: (endpoint: string | null) => void;
}) {
  return (
    <Stack gap={6} role="group" aria-label="Servis bilgisi">
      <Group justify="space-between" wrap="nowrap">
        <Title order={3} size="h4" style={{ wordBreak: 'break-word' }}>
          {service}
        </Title>
        <CloseButton aria-label="Seçimi kaldır" title="Seçimi kaldır (Esc)" onClick={onClear} />
      </Group>
      {endpoint ? (
        <Stack gap={4} align="flex-start">
          {/* Yol yalnızca eğik çizgilerden bölünür; {id} gibi parçalar ortadan kırılmaz. */}
          <Text size="sm" fw={600} ff="monospace">
            Endpoint:{' '}
            {endpoint.split('/').map((part, i) => (
              <Fragment key={i}>
                {i > 0 ? (
                  <>
                    <wbr />/
                  </>
                ) : null}
                {part}
              </Fragment>
            ))}
          </Text>
          <Button size="compact-xs" variant="light" onClick={() => onEndpointChange?.(null)}>
            Servis seviyesine dön
          </Button>
        </Stack>
      ) : null}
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

const endpointLabel = (e: ServiceEndpoint) => `${e.method} ${e.path}`;

/** Servisin sunduğu endpoint'ler (/services/{name}); birine tıklamak etkiyi o endpoint seviyesinde ister. */
function EndpointList({ detail, selected, onSelect }: {
  detail: ServiceDetailQuery;
  selected: string | null;
  onSelect?: (endpoint: string | null) => void;
}) {

  let body;
  if (detail.isPending) {
    body = (
      <Text size="sm" c="dimmed" role="status">
        Endpoint'ler yükleniyor
      </Text>
    );
  } else if (detail.isError) {
    // Ayrıntılı hata başlıkta gösterilir; aynı hata ikinci kez yazılmaz.
    body = (
      <Text size="sm" c="dimmed">
        Endpoint listesi alınamadı.
      </Text>
    );
  } else if (detail.data.endpoints.length === 0) {
    body = (
      <Text size="sm" c="dimmed">
        Bu servis için endpoint verisi yok.
      </Text>
    );
  } else {
    body = (
      <Stack gap={4}>
        {detail.data.endpoints.map((e) => {
          const label = endpointLabel(e);
          const active = label === selected;
          const callers = e.callers.length > 0 ? e.callers.join(', ') : 'çağıran gözlenmedi';
          return (
            <UnstyledButton
              key={label}
              aria-pressed={active}
              aria-label={`${label}, çağıranlar: ${callers}`}
              title={active ? 'Servis seviyesine dönmek için tekrar tıklayın' : 'Bu endpoint değişirse kim etkilenir?'}
              onClick={() => onSelect?.(active ? null : label)}
              p={4}
              style={{
                borderRadius: 'var(--mantine-radius-sm)',
                background: active ? 'var(--mantine-color-default-hover)' : undefined,
              }}
            >
              <Group gap={6} wrap="nowrap" align="flex-start">
                <Badge variant={active ? 'filled' : 'outline'} color="gray" size="sm" w={52} style={{ flexShrink: 0 }}>
                  {e.method}
                </Badge>
                <Stack gap={0} style={{ minWidth: 0 }}>
                  <Text size="sm" ff="monospace" fw={active ? 700 : 400} style={{ wordBreak: 'break-all' }}>
                    {e.path}
                  </Text>
                  <Text size="xs" c="dimmed">
                    {callers}
                  </Text>
                </Stack>
              </Group>
            </UnstyledButton>
          );
        })}
      </Stack>
    );
  }

  return <Section label="Endpoint'ler">{body}</Section>;
}

const SECTIONS_KEY = 'depmap.sidePanelSections';

/** Ekipler ve risk açıklaması yer açmak için katlanır; açık olanlar sekme oturumu boyunca korunur. */
function CollapsibleDetails({ impact }: { impact: ImpactResponse }) {
  const [open, setOpen] = useSessionStorage<string[]>({
    key: SECTIONS_KEY,
    defaultValue: [],
    getInitialValueInEffect: false,
  });

  return (
    <Accordion multiple value={open} onChange={setOpen} variant="contained" chevronPosition="right">
      <Accordion.Item value="teams">
        <Accordion.Control>
          <Text size="sm" fw={600}>
            Etkilenen ekipler ({impact.teams.length})
          </Text>
        </Accordion.Control>
        <Accordion.Panel>
          {impact.teams.length === 0 ? (
            <Text size="sm" c="dimmed">
              Etkilenen ekip yok.
            </Text>
          ) : (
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
          )}
        </Accordion.Panel>
      </Accordion.Item>

      <Accordion.Item value="risk">
        <Accordion.Control>
          <Text size="sm" fw={600}>
            Risk açıklaması ({impact.riskBreakdown.length} faktör)
          </Text>
        </Accordion.Control>
        <Accordion.Panel>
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
        </Accordion.Panel>
      </Accordion.Item>
    </Accordion>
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

function ImpactReport({ impact, depth, refreshing, onDepthChange, endpoints }: {
  impact: ImpactResponse;
  depth: number | undefined;
  refreshing: boolean;
  onDepthChange: (depth: number) => void;
  /** Endpoint listesi; panel sırasında özetle etkilenen servisler arasına yerleşir. */
  endpoints: ReactNode;
}) {
  const { summary } = impact;
  // Endpoint istendi ama platform veri bulamadı: sonuç servis seviyesindedir (sebep uyarılarda).
  const fellBack = impact.endpoint !== null && impact.granularity === 'SERVICE';
  const impacted = [...impact.impacted].sort(byRoleThenDistance);

  return (
    <Stack gap="md">
      <Section label="Etki özeti">
        <Stack gap="xs">
          <Group gap="xs">
            <RiskLevelBadge level={summary.riskLevel} size="lg" />
            <Text size="sm">
              Risk skoru <strong>{score.format(summary.riskScore)}</strong> / 100
            </Text>
          </Group>
          <Text size="sm">
            {summary.certainCount} kesin, {summary.potentialCount} potansiyel etkilenen servis;{' '}
            {summary.impactedTeams} ekip
          </Text>
          {summary.spofCandidate || summary.inCycle || summary.truncated || fellBack ? (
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
              {fellBack ? (
                <Badge color="yellow" variant="light" title="Endpoint seviyesi veri yok; etki servis seviyesinde hesaplandı">
                  Servis seviyesinde gösteriliyor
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

      {endpoints}

      <Section label="Etkilenen servisler">
        {impacted.length === 0 ? (
          <Text size="sm" c="dimmed">
            {impact.granularity === 'ENDPOINT' ? "Bu endpoint'ten etkilenen servis yok." : 'Bu servise bağımlı servis yok.'}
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

      <CollapsibleDetails impact={impact} />
    </Stack>
  );
}

function SelectedService({ service, depth, onDepthChange, onClear, endpoint = null, onEndpointChange }: SidePanelProps) {
  const impact = useImpact(impactParamsFor(service, depth, endpoint));
  // Başlık ve endpoint listesi aynı /services/{name} cevabını kullanır; istek bir kez gider.
  const detail = useServiceDetail(service);
  const endpoints = <EndpointList detail={detail} selected={endpoint} onSelect={onEndpointChange} />;

  let body;
  if (impact.isPending) {
    body = <LoadingState label="Etki analizi yükleniyor" />;
  } else if (impact.isError) {
    // Endpoint bulunamadıysa liste görünür kalır; kullanıcı başka bir endpoint seçebilir.
    body = (
      <Stack gap="md">
        <ErrorState error={impact.error} title="Etki analizi alınamadı" />
        {endpoints}
      </Stack>
    );
  } else {
    body = (
      <ImpactReport
        impact={impact.data}
        depth={depth}
        refreshing={impact.isPlaceholderData}
        onDepthChange={onDepthChange}
        endpoints={endpoints}
      />
    );
  }

  return (
    <Stack gap="md">
      <ServiceHeader
        service={service}
        detail={detail}
        endpoint={endpoint}
        onClear={onClear}
        onEndpointChange={onEndpointChange}
      />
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
      <ScrollArea style={{ flex: 1, minHeight: 0 }} offsetScrollbars>
        <SelectedService {...props} />
      </ScrollArea>
    </Paper>
  );
}
