import { act, fireEvent, screen, waitFor } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { ApiRequestError } from '../api/errors';
import { CriticalityArea } from '../layout/CriticalityArea';
import { MapArea } from '../layout/MapArea';
import { SidePanel } from '../layout/SidePanel';
import { TeamsArea } from '../layout/TeamsArea';
import { createFakeClient, ingestStatus } from '../test/fakeClient';
import { renderWithProviders } from '../test/render';
import { IngestStatusIndicator } from './IngestStatusIndicator';

function region() {
  return screen.getByRole('region', { name: 'Veri toplama durumu' });
}

describe('IngestStatusIndicator', () => {
  it('son turun bitiş saatini gösterir: lastRunAt (başlangıç) + lastRunDurationMs', async () => {
    const client = createFakeClient({
      getIngestStatus: vi.fn().mockResolvedValue(
        ingestStatus({ lastRunAt: '2026-12-13T16:33:57Z', lastRunDurationMs: 21_000 }),
      ),
    });
    renderWithProviders(<IngestStatusIndicator />, { client });

    expect(await screen.findByText('Hazır')).toBeInTheDocument();
    expect(region()).toHaveTextContent('Son tur bitti:');
    const time = region().querySelector('time');
    expect(time).toHaveAttribute('datetime', '2026-12-13T16:34:18.000Z');
    expect(time?.getAttribute('title')).toContain('21 sn');
    expect(screen.queryByText('Graf henüz hazır değil')).not.toBeInTheDocument();
  });

  it('süre bilinmiyorsa başlangıç saatini "başladı" diye gösterir', async () => {
    const client = createFakeClient({
      getIngestStatus: vi.fn().mockResolvedValue(
        ingestStatus({ lastRunAt: '2026-12-13T16:33:57Z', lastRunDurationMs: null }),
      ),
    });
    renderWithProviders(<IngestStatusIndicator />, { client });

    await screen.findByText('Hazır');
    expect(region()).toHaveTextContent('Son tur başladı:');
    expect(region().querySelector('time')).toHaveAttribute('datetime', '2026-12-13T16:33:57Z');
  });

  it('graphReady false iken "Graf henüz hazır değil" ve uyarıları gösterir', async () => {
    const warning = 'TRACE: pencerede servis çağrısı bulunamadı; yük üreteci çalışıyor mu?';
    const client = createFakeClient({
      getIngestStatus: vi.fn().mockResolvedValue(
        ingestStatus({ graphReady: false, lastRunAt: null, lastRunDurationMs: null, counts: null, warnings: [warning] }),
      ),
    });
    renderWithProviders(<IngestStatusIndicator />, { client });

    expect(await screen.findByText('Graf henüz hazır değil')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: '1 uyarı' }));
    expect(await screen.findByText(warning)).toBeInTheDocument();
  });

  it('durum alınamazsa hata gösterir, çökmez', async () => {
    const client = createFakeClient({
      getIngestStatus: vi.fn().mockRejectedValue(
        new ApiRequestError({ status: 0, code: 'NETWORK_ERROR', message: 'API adresine ulaşılamadı', hint: '' }),
      ),
    });
    renderWithProviders(<IngestStatusIndicator />, { client });

    expect(await screen.findByText('Durum alınamadı')).toBeInTheDocument();
  });

  it('RUNNING iken Yenile düğmesi devre dışıdır', async () => {
    const client = createFakeClient({ getIngestStatus: vi.fn().mockResolvedValue(ingestStatus({ state: 'RUNNING' })) });
    renderWithProviders(<IngestStatusIndicator />, { client });

    expect(await screen.findByText('Toplanıyor')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Yenile' })).toBeDisabled();
  });

  it('Yenile 202 dönünce durumu hemen tazeler', async () => {
    const client = createFakeClient();
    renderWithProviders(<IngestStatusIndicator />, { client });
    await screen.findByText('Hazır');
    expect(client.getIngestStatus).toHaveBeenCalledTimes(1);

    client.getIngestStatus.mockResolvedValue(ingestStatus({ state: 'RUNNING' }));
    fireEvent.click(screen.getByRole('button', { name: 'Yenile' }));

    await waitFor(() => expect(client.refreshIngest).toHaveBeenCalledTimes(1));
    expect(await screen.findByText('Toplanıyor')).toBeInTheDocument();
    expect(client.getIngestStatus).toHaveBeenCalledTimes(2);
  });

  it('Yenile 409 INGEST_RUNNING dönünce "Toplama sürüyor" bilgisini gösterir', async () => {
    const client = createFakeClient({
      refreshIngest: vi.fn().mockRejectedValue(
        new ApiRequestError({ status: 409, code: 'INGEST_RUNNING', message: 'Toplama zaten calisiyor', hint: '' }),
      ),
    });
    renderWithProviders(<IngestStatusIndicator />, { client });
    await screen.findByText('Hazır');

    fireEvent.click(screen.getByRole('button', { name: 'Yenile' }));

    expect(await screen.findByText('Toplama sürüyor')).toBeInTheDocument();
  });

  it('yeni turda ekipler listesi de yeniden çekilir', async () => {
    const client = createFakeClient();
    const { queryClient } = renderWithProviders(
      <>
        <IngestStatusIndicator />
        <TeamsArea highlightedTeam={null} onTeamToggle={() => {}} onSelect={() => {}} />
      </>,
      { client },
    );
    await screen.findByRole('table', { name: 'Ekipler ve servisleri' });
    await screen.findByText('Hazır');
    expect(client.getTeams).toHaveBeenCalledTimes(1);

    client.getIngestStatus.mockResolvedValue(ingestStatus({ lastRunAt: '2026-12-13T16:38:57Z' }));
    await act(() => queryClient.refetchQueries({ queryKey: ['ingestStatus'] }));

    await waitFor(() => expect(client.getTeams).toHaveBeenCalledTimes(2));
  });

  it('lastRunAt değişince graph sorgusu yeniden çağrılır', async () => {
    const client = createFakeClient();
    const { queryClient } = renderWithProviders(
      <>
        <IngestStatusIndicator />
        <MapArea />
      </>,
      { client },
    );
    await screen.findByTestId('graph-summary');
    await screen.findByText('Hazır');
    expect(client.getGraph).toHaveBeenCalledTimes(1);

    // Aynı tur tekrar okununca harita yenilenmez.
    await act(() => queryClient.refetchQueries({ queryKey: ['ingestStatus'] }));
    expect(client.getGraph).toHaveBeenCalledTimes(1);

    client.getIngestStatus.mockResolvedValue(ingestStatus({ lastRunAt: '2026-12-13T16:38:57Z' }));
    await act(() => queryClient.refetchQueries({ queryKey: ['ingestStatus'] }));

    await waitFor(() => expect(client.getGraph).toHaveBeenCalledTimes(2));
  });

  it('yeni turda açık yan panelin etki ve servis detayı da yeniden çekilir', async () => {
    const client = createFakeClient();
    const { queryClient } = renderWithProviders(
      <>
        <IngestStatusIndicator />
        <SidePanel service="account" onDepthChange={() => {}} onClear={() => {}} />
      </>,
      { client },
    );
    await screen.findByText('Yüksek risk');
    await screen.findByText('Hazır');
    expect(client.getImpact).toHaveBeenCalledTimes(1);
    expect(client.getServiceDetail).toHaveBeenCalledTimes(1);

    client.getIngestStatus.mockResolvedValue(ingestStatus({ lastRunAt: '2026-12-13T16:38:57Z' }));
    await act(() => queryClient.refetchQueries({ queryKey: ['ingestStatus'] }));

    await waitFor(() => expect(client.getImpact).toHaveBeenCalledTimes(2));
    await waitFor(() => expect(client.getServiceDetail).toHaveBeenCalledTimes(2));
  });

  it('yeni turda kritiklik tablosu ve döngüler de yeniden çekilir', async () => {
    const client = createFakeClient();
    const { queryClient } = renderWithProviders(
      <>
        <IngestStatusIndicator />
        <CriticalityArea selected={null} onSelect={() => {}} />
      </>,
      { client },
    );
    await screen.findByRole('table', { name: 'Kritiklik sıralaması' });
    await screen.findByText('Hazır');
    expect(client.getCriticality).toHaveBeenCalledTimes(1);
    expect(client.getCycles).toHaveBeenCalledTimes(1);

    client.getIngestStatus.mockResolvedValue(ingestStatus({ lastRunAt: '2026-12-13T16:38:57Z' }));
    await act(() => queryClient.refetchQueries({ queryKey: ['ingestStatus'] }));

    await waitFor(() => expect(client.getCriticality).toHaveBeenCalledTimes(2));
    await waitFor(() => expect(client.getCycles).toHaveBeenCalledTimes(2));
  });

  it('graphReady false→true geçişinde graph sorgusu yeniden çağrılır', async () => {
    const client = createFakeClient({
      getIngestStatus: vi.fn().mockResolvedValue(ingestStatus({ graphReady: false, lastRunAt: null })),
    });
    const { queryClient } = renderWithProviders(
      <>
        <IngestStatusIndicator />
        <MapArea />
      </>,
      { client },
    );
    await screen.findByText('Graf henüz hazır değil');
    await screen.findByTestId('graph-summary');
    expect(client.getGraph).toHaveBeenCalledTimes(1);

    client.getIngestStatus.mockResolvedValue(ingestStatus({ graphReady: true, lastRunAt: null }));
    await act(() => queryClient.refetchQueries({ queryKey: ['ingestStatus'] }));

    await waitFor(() => expect(client.getGraph).toHaveBeenCalledTimes(2));
  });
});
