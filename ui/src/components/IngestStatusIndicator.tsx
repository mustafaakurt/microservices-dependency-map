import { Badge, Button, Group, List, Loader, Popover, Text, Tooltip } from '@mantine/core';
import { toApiError } from '../api/errors';
import { useIngestStatus, useRefetchOnNewIngestRun, useRefreshIngest } from '../api/queries';
import type { IngestState } from '../api/types';

const STATE_LABELS: Record<IngestState, { label: string; color: string }> = {
  IDLE: { label: 'Hazır', color: 'gray' },
  RUNNING: { label: 'Toplanıyor', color: 'blue' },
  FAILED: { label: 'Son tur başarısız', color: 'red' },
};

function formatTime(iso: string): string {
  return new Date(iso).toLocaleTimeString('tr-TR', { hour: '2-digit', minute: '2-digit', second: '2-digit' });
}

/**
 * Sözleşmede lastRunAt turun başlangıcıdır; kullanıcıya verinin ne zamandan olduğunu söyleyen
 * bitiş saati (başlangıç + süre) gösterilir. Süre bilinmiyorsa başlangıç açıkça "başladı" diye yazılır.
 */
function LastRun({ startedAt, durationMs }: { startedAt: string; durationMs: number | null }) {
  if (durationMs === null) {
    return (
      <>
        Son tur başladı:{' '}
        <time dateTime={startedAt} title={startedAt}>
          {formatTime(startedAt)}
        </time>
      </>
    );
  }
  const endedAt = new Date(new Date(startedAt).getTime() + durationMs).toISOString();
  const seconds = Math.round(durationMs / 1000);
  return (
    <>
      Son tur bitti:{' '}
      <time dateTime={endedAt} title={`Başladı: ${formatTime(startedAt)}, süre: ${seconds} sn`}>
        {formatTime(endedAt)}
      </time>
    </>
  );
}

/** Durum çubuğu ve "Yenile" düğmesi (REST API Sözleşmesi bölüm 4). */
export function IngestStatusIndicator() {
  const status = useIngestStatus();
  const refresh = useRefreshIngest();
  useRefetchOnNewIngestRun(status.data);

  const data = status.data;
  const running = data?.state === 'RUNNING';
  const refreshError = refresh.isError ? toApiError(refresh.error) : null;

  let body;
  if (status.isPending) {
    body = (
      <Group gap={6} wrap="nowrap">
        <Loader size="xs" aria-hidden />
        <Text size="sm" c="dimmed" role="status">
          Durum yükleniyor
        </Text>
      </Group>
    );
  } else if (status.isError || !data) {
    const apiError = toApiError(status.error);
    body = (
      <Tooltip label={`${apiError.code}: ${apiError.message}`}>
        <Badge color="red" variant="light">
          Durum alınamadı
        </Badge>
      </Tooltip>
    );
  } else {
    const state = STATE_LABELS[data.state];
    body = (
      <>
        <Badge color={state.color} variant="light" leftSection={running ? <Loader size={10} aria-hidden /> : null}>
          {state.label}
        </Badge>
        {!data.graphReady ? (
          <Badge color="yellow" variant="outline">
            Graf henüz hazır değil
          </Badge>
        ) : null}
        <Text size="sm" c="dimmed">
          {data.lastRunAt ? (
            <LastRun startedAt={data.lastRunAt} durationMs={data.lastRunDurationMs} />
          ) : (
            'Son tur: henüz yok'
          )}
        </Text>
        {data.warnings.length > 0 ? (
          <Popover position="bottom-end" withArrow shadow="md">
            <Popover.Target>
              <Button size="compact-xs" variant="light" color="yellow">
                {data.warnings.length} uyarı
              </Button>
            </Popover.Target>
            <Popover.Dropdown maw={360}>
              <List size="sm" spacing={4}>
                {data.warnings.map((warning) => (
                  <List.Item key={warning}>{warning}</List.Item>
                ))}
              </List>
            </Popover.Dropdown>
          </Popover>
        ) : null}
      </>
    );
  }

  return (
    <Group component="section" aria-label="Veri toplama durumu" gap="xs" wrap="nowrap">
      {body}
      <Button
        size="compact-sm"
        variant="default"
        onClick={() => refresh.mutate()}
        disabled={running || status.isError}
        loading={refresh.isPending}
      >
        Yenile
      </Button>
      {refreshError ? (
        <Text size="sm" c={refreshError.code === 'INGEST_RUNNING' ? 'dimmed' : 'red'} role="status">
          {refreshError.code === 'INGEST_RUNNING' ? 'Toplama sürüyor' : `Yenileme başlatılamadı: ${refreshError.code}`}
        </Text>
      ) : null}
    </Group>
  );
}
