import { fireEvent, screen, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { ApiRequestError } from '../api/errors';
import { examples } from '../api/mock';
import { createFakeClient } from '../test/fakeClient';
import {
  BALANCE_ENDPOINT,
  balanceEndpointImpact,
  configWithMaxDepth,
  notificationImpact,
} from '../test/fixtures';
import { renderWithProviders } from '../test/render';
import { SidePanel } from './SidePanel';

function panel() {
  return screen.getByRole('complementary', { name: 'Servis ayrıntıları' });
}

function section(name: string) {
  return within(panel()).getByRole('region', { name });
}

const noop = () => {};

function escapeRegExp(text: string) {
  return text.replace(/[.*+?^${}()|[\]\\/]/g, '\\$&');
}

describe('SidePanel', () => {
  it('etki yüklenirken yükleniyor durumu gösterir', () => {
    const client = createFakeClient({ getImpact: vi.fn().mockReturnValue(new Promise(() => {})) });
    renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, { client });

    expect(within(panel()).getByText('Etki analizi yükleniyor')).toBeInTheDocument();
  });

  it('etki alınamazsa code, message ve hint gösterir, çökmez', async () => {
    const client = createFakeClient({
      getImpact: vi.fn().mockRejectedValue(
        new ApiRequestError({ status: 404, code: 'SERVICE_NOT_FOUND', message: 'Servis bulunamadi: acount',
          hint: 'Benzer servis: account' }),
      ),
    });
    renderWithProviders(<SidePanel service="acount" onDepthChange={noop} onClear={noop} />, { client });

    const alert = await within(panel()).findByRole('alert');
    expect(alert).toHaveTextContent('SERVICE_NOT_FOUND');
    expect(alert).toHaveTextContent('Servis bulunamadi: acount');
    expect(alert).toHaveTextContent('Benzer servis: account');
  });

  it('servis başlığı /services/{name} cevabından: ekip, iletişim, tier', async () => {
    const client = createFakeClient();
    renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, { client });

    const header = await within(panel()).findByRole('group', { name: 'Servis bilgisi' });
    expect(within(header).getByRole('heading', { name: 'account' })).toBeInTheDocument();
    expect(await within(header).findByText('Hesap Ekibi')).toBeInTheDocument();
    expect(within(header).getByText('#hesap-ekibi')).toBeInTheDocument();
    expect(within(header).getByText('Tier 1')).toBeInTheDocument();
    expect(client.getServiceDetail).toHaveBeenCalledWith('account');
  });

  it('risk seviyesi, skor ve özet sayıları görünür', async () => {
    renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, {
      client: createFakeClient(),
    });

    const summary = await within(panel()).findByRole('region', { name: 'Etki özeti' });
    expect(within(summary).getByText('Yüksek risk')).toBeInTheDocument();
    expect(summary).toHaveTextContent('71,3');
    expect(summary).toHaveTextContent('6 kesin');
    expect(summary).toHaveTextContent('0 potansiyel');
    expect(within(summary).getByText('SPOF adayı')).toBeInTheDocument();
    expect(within(summary).getByText('Döngü')).toBeInTheDocument();
  });

  it('riskBreakdown faktör faktör tabloda görünür', async () => {
    renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, {
      client: createFakeClient(),
    });

    fireEvent.click(await within(panel()).findByRole('button', { name: 'Risk açıklaması (5 faktör)' }));
    const rows = within(await within(panel()).findByRole('region', { name: /^Risk açıklaması/ }))
      .getAllByRole('row').slice(1);
    expect(rows.map((r) => r.textContent)).toEqual(
      examples.impact.riskBreakdown.map((f) =>
        expect.stringContaining(f.name),
      ),
    );
    const first = within(rows[0]!).getAllByRole('cell').map((c) => c.textContent);
    expect(first).toEqual(['Etki alani', '0,857', '35', '30,0']);
  });

  it('etkilenen servisler sınıf rozeti ve mesafeyle listelenir', async () => {
    renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, {
      client: createFakeClient(),
    });

    await within(panel()).findByRole('region', { name: 'Etkilenen servisler' });
    const items = within(section('Etkilenen servisler')).getAllByRole('listitem');
    expect(items).toHaveLength(6);
    const text = items.map((i) => i.textContent);
    expect(text.filter((t) => t?.includes('Doğrudan'))).toHaveLength(3);
    expect(text.filter((t) => t?.includes('Dolaylı'))).toHaveLength(3);
  });

  it('notification seçiliyken etkilenenlerin hepsi potansiyel', async () => {
    const client = createFakeClient({ getImpact: vi.fn().mockResolvedValue(notificationImpact) });
    renderWithProviders(<SidePanel service="notification" onDepthChange={noop} onClear={noop} />, { client });

    await within(panel()).findByRole('region', { name: 'Etkilenen servisler' });
    const items = within(section('Etkilenen servisler')).getAllByRole('listitem');
    expect(items).toHaveLength(3);
    items.forEach((i) => expect(i).toHaveTextContent('Potansiyel'));
  });

  it('etkilenen ekipler iletişim bilgisi ve servisleriyle listelenir', async () => {
    renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, {
      client: createFakeClient(),
    });

    fireEvent.click(await within(panel()).findByRole('button', { name: 'Etkilenen ekipler (6)' }));
    const rows = within(await within(panel()).findByRole('region', { name: /^Etkilenen ekipler/ }))
      .getAllByRole('row').slice(1);
    expect(rows).toHaveLength(examples.impact.teams.length);
    const channel = rows.find((r) => r.textContent?.includes('Kanallar Ekibi'));
    expect(channel).toHaveTextContent('#kanallar-ekibi');
    expect(channel).toHaveTextContent('channel-api');
  });

  it('warnings kullanıcıya gösterilir', async () => {
    const warning = 'Endpoint verisi yok; servis seviyesinde analiz yapıldı';
    const client = createFakeClient({
      getImpact: vi.fn().mockResolvedValue({ ...examples.impact, warnings: [warning] }),
    });
    renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, { client });

    const warnings = await within(panel()).findByRole('region', { name: 'Uyarılar' });
    expect(warnings).toHaveTextContent(warning);
  });

  it('uyarı yoksa uyarı alanı çıkmaz', async () => {
    renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, {
      client: createFakeClient(),
    });
    await within(panel()).findByRole('region', { name: 'Etki özeti' });
    expect(within(panel()).queryByRole('region', { name: 'Uyarılar' })).not.toBeInTheDocument();
  });

  describe('derinlik seçici', () => {
    it('yanıttaki derinliği gösterir; değişince yeni derinliği bildirir', async () => {
      const onDepthChange = vi.fn();
      renderWithProviders(<SidePanel service="account" onDepthChange={onDepthChange} onClear={noop} />, {
        client: createFakeClient(),
      });

      const select = await within(panel()).findByRole('combobox', { name: 'Derinlik' });
      expect(select).toHaveValue('5');
      fireEvent.change(select, { target: { value: '3' } });
      expect(onDepthChange).toHaveBeenCalledWith(3);
    });

    it('üst sınır /config analysis.maxDepth değerinden gelir (7)', async () => {
      const client = createFakeClient({ getConfig: vi.fn().mockResolvedValue(configWithMaxDepth(7)) });
      renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, { client });

      const select = await within(panel()).findByRole('combobox', { name: 'Derinlik' });
      await vi.waitFor(() => expect(within(select).getAllByRole('option')).toHaveLength(7));
      expect(within(select).getAllByRole('option').map((o) => o.textContent)).toEqual(
        ['1', '2', '3', '4', '5', '6', '7'],
      );
    });

    it('config alınamazsa seçici yerine yalnızca yanıttaki derinlik görünür', async () => {
      const client = createFakeClient({
        getConfig: vi.fn().mockRejectedValue(
          new ApiRequestError({ status: 0, code: 'NETWORK_ERROR', message: 'x', hint: '' }),
        ),
      });
      renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, { client });

      expect(await within(panel()).findByText('Derinlik: 5')).toBeInTheDocument();
      expect(within(panel()).queryByRole('combobox', { name: 'Derinlik' })).not.toBeInTheDocument();
    });
  });

  describe('endpoint seviyesi (D4)', () => {
    it('servis ayrıntılarında endpoint listesi çağıranlarıyla görünür', async () => {
      renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, {
        client: createFakeClient(),
      });

      const list = await within(panel()).findByRole('region', { name: "Endpoint'ler" });
      const balance = await within(list).findByRole('button', { name: new RegExp(`^${escapeRegExp(BALANCE_ENDPOINT)}`) });
      expect(balance).toHaveTextContent('channel-api, transfer');
      expect(balance).toHaveAttribute('aria-pressed', 'false');
      expect(within(list).getByRole('button', { name: /^GET \/accounts\/summary/ })).toHaveTextContent('customer');
    });

    it('endpoint verisi yoksa listede bunu söyler', async () => {
      const client = createFakeClient({
        getServiceDetail: vi.fn().mockResolvedValue({ ...examples.serviceDetail, endpoints: [] }),
      });
      renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, { client });

      const list = await within(panel()).findByRole('region', { name: "Endpoint'ler" });
      expect(await within(list).findByText('Bu servis için endpoint verisi yok.')).toBeInTheDocument();
    });

    it("endpoint'e tıklamak endpoint seçimini bildirir", async () => {
      const onEndpointChange = vi.fn();
      renderWithProviders(
        <SidePanel service="account" onDepthChange={noop} onClear={noop} onEndpointChange={onEndpointChange} />,
        { client: createFakeClient() },
      );

      const list = await within(panel()).findByRole('region', { name: "Endpoint'ler" });
      fireEvent.click(await within(list).findByRole('button', { name: new RegExp(`^${escapeRegExp(BALANCE_ENDPOINT)}`) }));
      expect(onEndpointChange).toHaveBeenCalledWith(BALANCE_ENDPOINT);
    });

    it('endpoint modunda etki endpoint parametresiyle istenir, başlıkta endpoint yazar ve geri dönülür', async () => {
      const onEndpointChange = vi.fn();
      const client = createFakeClient({ getImpact: vi.fn().mockResolvedValue(balanceEndpointImpact) });
      renderWithProviders(
        <SidePanel service="account" endpoint={BALANCE_ENDPOINT} onDepthChange={noop} onClear={noop}
          onEndpointChange={onEndpointChange} />,
        { client },
      );

      const header = within(panel()).getByRole('group', { name: 'Servis bilgisi' });
      expect(within(header).getByText(`Endpoint: ${BALANCE_ENDPOINT}`)).toBeInTheDocument();
      await within(panel()).findByRole('region', { name: 'Etkilenen servisler' });
      expect(client.getImpact).toHaveBeenCalledWith({ service: 'account', endpoint: BALANCE_ENDPOINT });
      const items = within(section('Etkilenen servisler')).getAllByRole('listitem');
      expect(items.map((i) => i.textContent)).not.toEqual(expect.arrayContaining([expect.stringContaining('customer')]));
      expect(items).toHaveLength(4);
      expect(within(section("Endpoint'ler")).getByRole('button', { name: new RegExp(`^${escapeRegExp(BALANCE_ENDPOINT)}`) }))
        .toHaveAttribute('aria-pressed', 'true');

      fireEvent.click(within(header).getByRole('button', { name: 'Servis seviyesine dön' }));
      expect(onEndpointChange).toHaveBeenCalledWith(null);
    });

    it('granularity SERVICE dönerse servis seviyesine düşüldüğü ve uyarı görünür', async () => {
      const warning = 'bu serviste endpoint verisi yok, servis seviyesine düşüldü';
      const client = createFakeClient({
        getImpact: vi.fn().mockResolvedValue({ ...examples.impact, endpoint: 'GET /ledger', warnings: [warning] }),
      });
      renderWithProviders(
        <SidePanel service="account" endpoint="GET /ledger" onDepthChange={noop} onClear={noop} />,
        { client },
      );

      const summary = await within(panel()).findByRole('region', { name: 'Etki özeti' });
      expect(within(summary).getByText('Servis seviyesinde gösteriliyor')).toBeInTheDocument();
      expect(section('Uyarılar')).toHaveTextContent(warning);
    });

    it('ENDPOINT_NOT_FOUND hatası code, message ve hint ile görünür; geri dönüş düğmesi kalır', async () => {
      const client = createFakeClient({
        getImpact: vi.fn().mockRejectedValue(new ApiRequestError({ status: 404, code: 'ENDPOINT_NOT_FOUND',
          message: 'Endpoint bulunamadi: account GET /accounts/{id}', hint: `En yakın endpoint: ${BALANCE_ENDPOINT}` })),
      });
      renderWithProviders(
        <SidePanel service="account" endpoint="GET /accounts/{id}" onDepthChange={noop} onClear={noop} />,
        { client },
      );

      const alert = await within(panel()).findByRole('alert');
      expect(alert).toHaveTextContent('ENDPOINT_NOT_FOUND');
      expect(alert).toHaveTextContent(`En yakın endpoint: ${BALANCE_ENDPOINT}`);
      expect(within(panel()).getByRole('button', { name: 'Servis seviyesine dön' })).toBeInTheDocument();
    });
  });

  describe('katlanır bölümler', () => {
    it('Etkilenen ekipler ve Risk açıklaması açılışta kapalı, başlıklarında sayı var', async () => {
      renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, {
        client: createFakeClient(),
      });

      const teams = await within(panel()).findByRole('button', { name: 'Etkilenen ekipler (6)' });
      const risk = within(panel()).getByRole('button', { name: 'Risk açıklaması (5 faktör)' });
      expect(teams).toHaveAttribute('aria-expanded', 'false');
      expect(risk).toHaveAttribute('aria-expanded', 'false');
      expect(within(panel()).queryByRole('region', { name: /^Etkilenen ekipler/ })).not.toBeInTheDocument();
      expect(within(panel()).queryByRole('region', { name: /^Risk açıklaması/ })).not.toBeInTheDocument();
    });

    it('tıklayınca içerik görünür', async () => {
      renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, {
        client: createFakeClient(),
      });

      const risk = await within(panel()).findByRole('button', { name: 'Risk açıklaması (5 faktör)' });
      fireEvent.click(risk);

      expect(risk).toHaveAttribute('aria-expanded', 'true');
      const region = await within(panel()).findByRole('region', { name: /^Risk açıklaması/ });
      expect(within(region).getByText('Etki alani')).toBeVisible();
    });

    it('açık bölüm başka servise geçince açık kalır', async () => {
      const { rerender } = renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, {
        client: createFakeClient(),
      });
      fireEvent.click(await within(panel()).findByRole('button', { name: 'Etkilenen ekipler (6)' }));

      rerender(<SidePanel service="customer" onDepthChange={noop} onClear={noop} />);

      expect(await within(panel()).findByRole('button', { name: /^Etkilenen ekipler/ }))
        .toHaveAttribute('aria-expanded', 'true');
      expect(within(panel()).getByRole('button', { name: /^Risk açıklaması/ }))
        .toHaveAttribute('aria-expanded', 'false');
    });

    it('panel sırası: başlık, özet, endpoint listesi, etkilenen servisler, ekipler, risk açıklaması', async () => {
      renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={noop} />, {
        client: createFakeClient(),
      });
      await within(panel()).findByRole('button', { name: /^Risk açıklaması/ });

      const order = [
        within(panel()).getByRole('group', { name: 'Servis bilgisi' }),
        section('Etki özeti'),
        section("Endpoint'ler"),
        section('Etkilenen servisler'),
        within(panel()).getByRole('button', { name: /^Etkilenen ekipler/ }),
        within(panel()).getByRole('button', { name: /^Risk açıklaması/ }),
      ];
      for (let i = 1; i < order.length; i++) {
        expect(order[i - 1]!.compareDocumentPosition(order[i]!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
      }
    });
  });

  it('"Seçimi kaldır" düğmesi seçimi temizler', async () => {
    const onClear = vi.fn();
    renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={onClear} />, {
      client: createFakeClient(),
    });

    fireEvent.click(await within(panel()).findByRole('button', { name: 'Seçimi kaldır' }));
    expect(onClear).toHaveBeenCalledTimes(1);
  });
});
