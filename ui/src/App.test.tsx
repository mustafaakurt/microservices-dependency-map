import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { App } from './App';
import { createHttpClient } from './api/client';
import { createMockClient } from './api/mock';
import { examples } from './api/mock';
import { lastCy } from './test/cytoscapeHeadless';
import { createFakeClient } from './test/fakeClient';
import { BALANCE_ENDPOINT, balanceEndpointImpact, notificationImpact } from './test/fixtures';
import { renderWithProviders } from './test/render';

describe('App (mock mod)', () => {
  it('açılışta yalnızca harita görünür: yan panel ve kritiklik alanı DOM\'da yok', async () => {
    renderWithProviders(<App />);

    expect(screen.getByRole('region', { name: 'Bağımlılık haritası' })).toBeInTheDocument();
    await screen.findByTestId('graph-summary');
    expect(screen.queryByRole('complementary', { name: 'Servis ayrıntıları' })).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Kritiklik tablosu' })).not.toBeInTheDocument();
  });

  it('örnek yanıtları TanStack Query üzerinden okur', async () => {
    renderWithProviders(<App />);

    const map = screen.getByRole('region', { name: 'Bağımlılık haritası' });
    expect(within(map).getByRole('status')).toHaveTextContent('yükleniyor');
    expect(await within(map).findByTestId('graph-summary')).toHaveTextContent('8 servis, 12 bağımlılık');
  });

  it('tema anahtarı erişilebilir adla görünür', () => {
    renderWithProviders(<App />);
    expect(screen.getByRole('button', { name: /temaya geç/ })).toBeInTheDocument();
  });
});

describe('App (servis seçimi ve etki boyama)', () => {
  async function renderAndSelect(service: string, client = createFakeClient()) {
    const { queryClient } = renderWithProviders(<App />, { client });
    await screen.findByTestId('graph-summary');
    act(() => {
      lastCy().getElementById(service).emit('tap');
    });
    return Object.assign(client, { queryClient });
  }

  const sidePanel = () => screen.getByRole('complementary', { name: 'Servis ayrıntıları' });
  const panelClosed = () =>
    expect(screen.queryByRole('complementary', { name: 'Servis ayrıntıları' })).not.toBeInTheDocument();

  it('servis seçilince servis ayrıntıları paneli açılır', async () => {
    renderWithProviders(<App />, { client: createFakeClient() });
    await screen.findByTestId('graph-summary');
    panelClosed();

    act(() => {
      lastCy().getElementById('account').emit('tap');
    });

    expect(sidePanel()).toBeInTheDocument();
    expect(within(sidePanel()).getByRole('heading', { name: 'account' })).toBeInTheDocument();
  });

  it('kapat düğmesi paneli kapatır, seçimi temizler ve harita risk moduna döner', async () => {
    await renderAndSelect('account');
    await within(sidePanel()).findByText('Yüksek risk');

    fireEvent.click(within(sidePanel()).getByRole('button', { name: 'Seçimi kaldır' }));

    panelClosed();
    expect(lastCy().nodes('.impact-changed, .impact-direct, .impact-none')).toHaveLength(0);
  });

  it('yeni graf verisi gelince harita yeniden kurulmaz; seçim, panel ve boyama korunur', async () => {
    const client = await renderAndSelect('account');
    await within(sidePanel()).findByText('Yüksek risk');
    const cy = lastCy();

    // S3 sonrası: #9 kesinleşir, düğüm kümesi aynı kalır.
    const after = structuredClone(examples.graph);
    const edge9 = after.edges.find((e) => e.id === 'transfer->notification')!;
    Object.assign(edge9, { sources: ['TRACE', 'STATIC'], confidence: 8, class: 'KESIN' });
    client.getGraph.mockResolvedValue(after);
    await act(() => client.queryClient.invalidateQueries({ queryKey: ['graph'] }));

    await waitFor(() => expect(cy.getElementById('transfer->notification').data('dependencyClass')).toBe('KESIN'));
    // Nesnenin kendisi karşılaştırılmaz: başarısızlıkta Cytoscape örneğinin dökümü belleği taşırır.
    expect(lastCy() === cy).toBe(true);
    expect(cy.getElementById('account').hasClass('impact-changed')).toBe(true);
    expect(within(sidePanel()).getByRole('heading', { name: 'account' })).toBeInTheDocument();
  });

  it('seçim yokken harita lejantı risk modundadır', async () => {
    renderWithProviders(<App />, { client: createFakeClient() });
    await screen.findByTestId('graph-summary');
    expect(screen.getByRole('list', { name: 'Harita lejantı: risk modu' })).toBeInTheDocument();
  });

  it('account seçilince 6 servis boyanır, panel risk seviyesini gösterir, lejant etki moduna geçer', async () => {
    const client = await renderAndSelect('account');

    expect(await within(sidePanel()).findByText('Yüksek risk')).toBeInTheDocument();
    expect(client.getImpact).toHaveBeenCalledWith({ service: 'account' });
    await waitFor(() => expect(lastCy().nodes('.impact-direct, .impact-indirect')).toHaveLength(6));
    expect(lastCy().getElementById('account').hasClass('impact-changed')).toBe(true);
    expect(screen.getByRole('list', { name: 'Harita lejantı: etki modu' })).toBeInTheDocument();
  });

  it('notification seçilince etkilenenler potansiyel sınıfında boyanır', async () => {
    const client = createFakeClient({ getImpact: vi.fn().mockResolvedValue(notificationImpact) });
    await renderAndSelect('notification', client);

    await waitFor(() => expect(lastCy().nodes('.impact-potential')).toHaveLength(3));
    expect(lastCy().nodes('.impact-direct, .impact-indirect')).toHaveLength(0);
  });

  it('derinlik değişince etki yeni derinlikle yeniden istenir', async () => {
    const client = await renderAndSelect('account');
    const select = await within(sidePanel()).findByRole('combobox', { name: 'Derinlik' });

    fireEvent.change(select, { target: { value: '2' } });

    await waitFor(() => expect(client.getImpact).toHaveBeenCalledWith({ service: 'account', depth: 2 }));
  });

  it('boş alana tıklayınca seçim kalkar ve harita risk moduna döner', async () => {
    await renderAndSelect('account');
    await within(sidePanel()).findByText('Yüksek risk');

    act(() => {
      lastCy().emit('tap');
    });

    panelClosed();
    expect(lastCy().nodes('.impact-changed, .impact-direct, .impact-none')).toHaveLength(0);
    expect(screen.getByRole('list', { name: 'Harita lejantı: risk modu' })).toBeInTheDocument();
  });

  it('Esc paneli kapatır ve seçimi kaldırır', async () => {
    await renderAndSelect('account');
    await within(sidePanel()).findByText('Yüksek risk');

    fireEvent.keyDown(document.body, { key: 'Escape' });

    panelClosed();
    expect(lastCy().nodes('.impact-changed')).toHaveLength(0);
  });
  describe('endpoint seviyesi (D4)', () => {
    function endpointClient() {
      return createFakeClient({
        getImpact: vi.fn().mockImplementation(async (params: { endpoint?: string }) =>
          params.endpoint === BALANCE_ENDPOINT ? balanceEndpointImpact : examples.impact),
      });
    }
    const balanceButton = () =>
      within(sidePanel()).findByRole('button', { name: /^GET \/accounts\/\{id\}\/balance/ });

    it("endpoint'e tıklayınca etki endpoint parametresiyle istenir, harita 4 servisi boyar, customer boyanmaz", async () => {
      const client = await renderAndSelect('account', endpointClient());
      await waitFor(() => expect(lastCy().nodes('.impact-direct, .impact-indirect')).toHaveLength(6));

      fireEvent.click(await balanceButton());

      await waitFor(() =>
        expect(client.getImpact).toHaveBeenCalledWith({ service: 'account', endpoint: BALANCE_ENDPOINT }));
      await waitFor(() => expect(lastCy().nodes('.impact-direct, .impact-indirect')).toHaveLength(4));
      expect(lastCy().getElementById('customer').hasClass('impact-none')).toBe(true);
      expect(lastCy().getElementById('account').hasClass('impact-changed')).toBe(true);
      expect(within(sidePanel()).getByText(`Endpoint: ${BALANCE_ENDPOINT}`)).toBeInTheDocument();
    });

    it('"Servis seviyesine dön" servis seviyesi etkiye geri döner', async () => {
      const client = await renderAndSelect('account', endpointClient());
      fireEvent.click(await balanceButton());
      await waitFor(() => expect(lastCy().nodes('.impact-direct, .impact-indirect')).toHaveLength(4));

      fireEvent.click(within(sidePanel()).getByRole('button', { name: 'Servis seviyesine dön' }));

      await waitFor(() => expect(lastCy().nodes('.impact-direct, .impact-indirect')).toHaveLength(6));
      expect(within(sidePanel()).queryByText(`Endpoint: ${BALANCE_ENDPOINT}`)).not.toBeInTheDocument();
      expect(client.getImpact).toHaveBeenLastCalledWith({ service: 'account' });
    });

    it('başka servis seçilince endpoint seçimi sıfırlanır', async () => {
      const client = await renderAndSelect('account', endpointClient());
      fireEvent.click(await balanceButton());
      await waitFor(() =>
        expect(client.getImpact).toHaveBeenCalledWith({ service: 'account', endpoint: BALANCE_ENDPOINT }));

      act(() => {
        lastCy().getElementById('customer').emit('tap');
      });

      await waitFor(() => expect(client.getImpact).toHaveBeenLastCalledWith({ service: 'customer' }));
      expect(within(sidePanel()).queryByText(/^Endpoint:/)).not.toBeInTheDocument();
    });
  });
});

describe('App (kritiklik tablosu alt paneli)', () => {
  const toggle = () => screen.getByRole('button', { name: 'Kritiklik tablosu' });
  const table = () => screen.getByRole('table', { name: 'Kritiklik sıralaması' });
  const rowOf = (service: string) =>
    within(table()).getAllByRole('row').find((row) => row.getAttribute('data-service') === service)!;
  const sidePanel = () => screen.getByRole('complementary', { name: 'Servis ayrıntıları' });

  async function openPanel(client = createFakeClient()) {
    const result = renderWithProviders(<App />, { client });
    await screen.findByTestId('graph-summary');
    fireEvent.click(toggle());
    await screen.findByRole('table', { name: 'Kritiklik sıralaması' });
    return { ...result, client };
  }

  it('harita başlığındaki düğme alt paneli açar ve kapatır', async () => {
    renderWithProviders(<App />, { client: createFakeClient() });
    await screen.findByTestId('graph-summary');
    expect(toggle()).toHaveAttribute('aria-expanded', 'false');
    expect(screen.queryByRole('region', { name: 'Kritiklik tablosu' })).not.toBeInTheDocument();

    fireEvent.click(toggle());
    expect(toggle()).toHaveAttribute('aria-expanded', 'true');
    expect(await screen.findByRole('region', { name: 'Kritiklik tablosu' })).toBeInTheDocument();
    await screen.findByRole('table', { name: 'Kritiklik sıralaması' });
    expect(within(table()).getAllByRole('row')[1]).toHaveAttribute('data-service', 'account');

    fireEvent.click(toggle());
    expect(toggle()).toHaveAttribute('aria-expanded', 'false');
    expect(screen.queryByRole('region', { name: 'Kritiklik tablosu' })).not.toBeInTheDocument();
  });

  it('alt panel iki sekmelidir: Kritiklik açılışta seçili, Ekipler etkin', async () => {
    await openPanel();

    expect(screen.getByRole('tab', { name: 'Kritiklik' })).toHaveAttribute('aria-selected', 'true');
    expect(screen.getByRole('tab', { name: 'Ekipler' })).toBeEnabled();
  });

  it('ayrıntılı sütunlar anahtarı fanOut, betweenness ve callVolume sütunlarını açar', async () => {
    await openPanel();
    expect(screen.queryByRole('columnheader', { name: /Fan-out/ })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('switch', { name: 'Ayrıntılı sütunlar' }));

    expect(screen.getByRole('columnheader', { name: /Fan-out/ })).toBeInTheDocument();
    expect(screen.getByRole('columnheader', { name: /Aracılık/ })).toBeInTheDocument();
    expect(screen.getByRole('columnheader', { name: /Çağrı hacmi/ })).toBeInTheDocument();
  });

  it('açık/kapalı durumu oturum içinde korunur', async () => {
    const { unmount } = await openPanel();
    unmount();

    renderWithProviders(<App />, { client: createFakeClient() });
    expect(await screen.findByRole('region', { name: 'Kritiklik tablosu' })).toBeInTheDocument();
    expect(toggle()).toHaveAttribute('aria-expanded', 'true');
  });

  it('satıra tıklayınca haritada servis seçilir ve servis ayrıntıları paneli açılır', async () => {
    await openPanel();

    fireEvent.click(rowOf('account'));

    expect(within(sidePanel()).getByRole('heading', { name: 'account' })).toBeInTheDocument();
    await waitFor(() => expect(lastCy().getElementById('account').hasClass('impact-changed')).toBe(true));
    expect(rowOf('account')).toHaveAttribute('aria-selected', 'true');
  });

  it('haritada düğüm seçilince tablodaki satır seçili görünür (iki yönlü seçim)', async () => {
    await openPanel();
    expect(rowOf('customer')).toHaveAttribute('aria-selected', 'false');

    act(() => {
      lastCy().getElementById('customer').emit('tap');
    });

    expect(rowOf('customer')).toHaveAttribute('aria-selected', 'true');
    expect(rowOf('account')).toHaveAttribute('aria-selected', 'false');
  });
});

describe('App (Ekipler sekmesi ve ekip vurgusu)', () => {
  const teamsTable = () => screen.getByRole('table', { name: 'Ekipler ve servisleri' });
  const teamRow = (team: string) =>
    within(teamsTable()).getAllByRole('row').find((row) => row.getAttribute('data-team') === team)!;
  const sidePanel = () => screen.queryByRole('complementary', { name: 'Servis ayrıntıları' });
  const memberIds = () => lastCy().nodes('.team-member').map((n) => n.id()).sort();
  const legendTitle = () => screen.queryByText('Ekip: Hesap Ekibi');

  async function openTeams(client = createFakeClient()) {
    renderWithProviders(<App />, { client });
    await screen.findByTestId('graph-summary');
    fireEvent.click(screen.getByRole('button', { name: 'Kritiklik tablosu' }));
    fireEvent.click(await screen.findByRole('tab', { name: 'Ekipler' }));
    await screen.findByRole('table', { name: 'Ekipler ve servisleri' });
    return client;
  }

  it('Ekipler sekmesi tüm ekipleri listeler', async () => {
    await openTeams();
    expect(within(teamsTable()).getAllByRole('row')).toHaveLength(7);
  });

  it('ekibe tıklayınca ekip servisleri vurgulanır, diğerleri soluklaşır, lejant "Ekip: <ad>" gösterir', async () => {
    await openTeams();

    fireEvent.click(teamRow('Hesap Ekibi'));

    expect(memberIds()).toEqual(['account', 'core-banking', 'ledger']);
    expect(lastCy().getElementById('transfer').hasClass('team-none')).toBe(true);
    expect(legendTitle()).toBeInTheDocument();
    expect(screen.getByRole('list', { name: 'Harita lejantı: ekip modu' })).toBeInTheDocument();
    expect(teamRow('Hesap Ekibi')).toHaveAttribute('aria-selected', 'true');
  });

  it('aynı ekibe tekrar tıklama vurguyu kaldırır', async () => {
    await openTeams();
    fireEvent.click(teamRow('Hesap Ekibi'));
    fireEvent.click(teamRow('Hesap Ekibi'));

    expect(lastCy().elements('.team-member, .team-none')).toHaveLength(0);
    expect(legendTitle()).not.toBeInTheDocument();
  });

  it('Esc vurguyu kaldırır ve harita risk moduna döner', async () => {
    await openTeams();
    fireEvent.click(teamRow('Hesap Ekibi'));
    expect(memberIds()).toHaveLength(3);

    fireEvent.keyDown(document, { key: 'Escape' });

    expect(lastCy().elements('.team-member, .team-none')).toHaveLength(0);
    expect(screen.getByRole('list', { name: 'Harita lejantı: risk modu' })).toBeInTheDocument();
  });

  it('servis seçiliyken ekibe tıklama seçimi temizler (yan panel kapanır)', async () => {
    await openTeams();
    act(() => {
      lastCy().getElementById('fraud').emit('tap');
    });
    expect(sidePanel()).toBeInTheDocument();

    fireEvent.click(teamRow('Hesap Ekibi'));

    expect(sidePanel()).not.toBeInTheDocument();
    expect(memberIds()).toEqual(['account', 'core-banking', 'ledger']);
  });

  it('ekibin servis adına tıklayınca servis seçilir, yan panel açılır ve ekip vurgusu kalkar', async () => {
    await openTeams();
    fireEvent.click(teamRow('Hesap Ekibi'));

    fireEvent.click(within(teamRow('Hesap Ekibi')).getByRole('button', { name: 'account servisini seç' }));

    expect(within(sidePanel()!).getByRole('heading', { name: 'account' })).toBeInTheDocument();
    expect(lastCy().elements('.team-member, .team-none')).toHaveLength(0);
    await waitFor(() => expect(lastCy().getElementById('account').hasClass('impact-changed')).toBe(true));
  });

  it('haritada düğüm seçilince ekip vurgusu kalkar', async () => {
    await openTeams();
    fireEvent.click(teamRow('Hesap Ekibi'));

    act(() => {
      lastCy().getElementById('customer').emit('tap');
    });

    expect(lastCy().elements('.team-member, .team-none')).toHaveLength(0);
    expect(sidePanel()).toBeInTheDocument();
  });

  it('alt panel kapanınca ekip vurgusu kalkar', async () => {
    await openTeams();
    fireEvent.click(teamRow('Hesap Ekibi'));

    fireEvent.click(screen.getByRole('button', { name: 'Alt paneli kapat' }));

    expect(lastCy().elements('.team-member, .team-none')).toHaveLength(0);
    expect(legendTitle()).not.toBeInTheDocument();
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
    expect(screen.queryByText(/mock veri/i)).not.toBeInTheDocument();
  });

  it('mock rozeti yalnızca mock istemcide görünür', () => {
    renderWithProviders(<App />, { client: createMockClient() });
    expect(screen.getByText(/mock veri/i)).toBeInTheDocument();
  });
});
