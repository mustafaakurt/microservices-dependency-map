import { screen, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { App } from './App';
import { createHttpClient } from './api/client';
import { createMockClient } from './api/mock';
import { examples } from './api/mock';
import { renderWithProviders } from './test/render';

describe('App (mock mod)', () => {
  it('harita, yan panel ve tablo alanlarını gösterir', () => {
    renderWithProviders(<App />);

    expect(screen.getByRole('region', { name: 'Bağımlılık haritası' })).toBeInTheDocument();
    expect(screen.getByRole('complementary', { name: 'Servis ayrıntıları' })).toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'Kritiklik tablosu' })).toBeInTheDocument();
  });

  it('örnek yanıtları TanStack Query üzerinden okur', async () => {
    renderWithProviders(<App />);

    const map = screen.getByRole('region', { name: 'Bağımlılık haritası' });
    expect(within(map).getByRole('status')).toHaveTextContent('yükleniyor');
    expect(await within(map).findByTestId('graph-summary')).toHaveTextContent('8 servis, 12 bağımlılık');

    const table = screen.getByRole('region', { name: 'Kritiklik tablosu' });
    expect(await within(table).findByTestId('criticality-summary')).toHaveTextContent('8 servis');
  });

  it('tema anahtarı erişilebilir adla görünür', () => {
    renderWithProviders(<App />);
    expect(screen.getByRole('button', { name: /temaya geç/ })).toBeInTheDocument();
  });
});

function json(body: unknown, status: number): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
}

/** Gerçek HTTP istemcisi, sahte fetch: yol başına yanıt. */
function realClient(routes: Record<string, () => Promise<Response>>) {
  const fetchMock = vi.fn((url: string) => {
    const path = url.replace('http://api.test/api/v1', '').split('?')[0] ?? '';
    const route = routes[path];
    return route ? route() : Promise.resolve(json({}, 404));
  });
  return { client: createHttpClient('http://api.test/api/v1', fetchMock as unknown as typeof fetch), fetchMock };
}

const notReady = {
  status: 503,
  code: 'GRAPH_NOT_READY',
  message: 'Grafta henüz servis yok',
  hint: "İlk veri toplama turunun Neo4j'ye yazılmasını bekleyin",
};

describe('App (gerçek mod)', () => {
  it('graf hazır değilken anlaşılır mesaj gösterir, sayfa çökmez', async () => {
    const { client } = realClient({
      '/graph': () => Promise.resolve(json(notReady, 503)),
      '/criticality': () => Promise.resolve(json(notReady, 503)),
      '/ingest/status': () => Promise.resolve(json(examples.ingestStatusInitial, 200)),
    });
    renderWithProviders(<App />, { client });

    const map = screen.getByRole('region', { name: 'Bağımlılık haritası' });
    const alert = await within(map).findByRole('alert');
    expect(alert).toHaveTextContent('Graf henüz hazır değil');
    expect(alert).toHaveTextContent('GRAPH_NOT_READY');
    expect(alert).toHaveTextContent("Neo4j'ye yazılmasını bekleyin");

    const table = screen.getByRole('region', { name: 'Kritiklik tablosu' });
    expect(await within(table).findByRole('alert')).toHaveTextContent('Graf henüz hazır değil');
  });

  it('platform kapalıyken platforma ulaşılamadığını söyler', async () => {
    const down = () => Promise.reject(new TypeError('Failed to fetch'));
    const { client } = realClient({ '/graph': down, '/criticality': down, '/ingest/status': down });
    renderWithProviders(<App />, { client });

    const map = screen.getByRole('region', { name: 'Bağımlılık haritası' });
    const alert = await within(map).findByRole('alert');
    expect(alert).toHaveTextContent('Platforma ulaşılamadı');
    expect(alert).toHaveTextContent('http://api.test/api/v1');
  });

  it('gerçek veriyle haritayı doldurur ve mock rozeti göstermez', async () => {
    const { client, fetchMock } = realClient({
      '/graph': () => Promise.resolve(json(examples.graph, 200)),
      '/criticality': () => Promise.resolve(json(examples.criticality, 200)),
      '/ingest/status': () => Promise.resolve(json(examples.ingestStatus, 200)),
    });
    renderWithProviders(<App />, { client });

    const map = screen.getByRole('region', { name: 'Bağımlılık haritası' });
    expect(await within(map).findByTestId('graph-summary')).toHaveTextContent('8 servis, 12 bağımlılık');
    expect(fetchMock).toHaveBeenCalledWith('http://api.test/api/v1/graph', expect.anything());
    expect(fetchMock).toHaveBeenCalledWith('http://api.test/api/v1/criticality', expect.anything());
    expect(screen.queryByText(/mock veri/i)).not.toBeInTheDocument();
  });

  it('mock rozeti yalnızca mock istemcide görünür', () => {
    renderWithProviders(<App />, { client: createMockClient() });
    expect(screen.getByText(/mock veri/i)).toBeInTheDocument();
  });
});
