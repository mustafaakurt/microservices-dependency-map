import { fireEvent, screen, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { ApiRequestError } from '../api/errors';
import { examples } from '../api/mock';
import { createFakeClient } from '../test/fakeClient';
import { configWithMaxDepth, notificationImpact } from '../test/fixtures';
import { renderWithProviders } from '../test/render';
import { SidePanel } from './SidePanel';

function panel() {
  return screen.getByRole('complementary', { name: 'Servis ayrıntıları' });
}

function section(name: string) {
  return within(panel()).getByRole('region', { name });
}

const noop = () => {};

describe('SidePanel', () => {
  it('seçim yokken servis seçmeye davet eder ve API çağırmaz', () => {
    const client = createFakeClient();
    renderWithProviders(<SidePanel service={null} onDepthChange={noop} onClear={noop} />, { client });

    expect(panel()).toHaveTextContent('bir servis seçin');
    expect(client.getImpact).not.toHaveBeenCalled();
    expect(client.getServiceDetail).not.toHaveBeenCalled();
  });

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

    await within(panel()).findByRole('region', { name: 'Risk açıklaması' });
    const rows = within(section('Risk açıklaması')).getAllByRole('row').slice(1);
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

    await within(panel()).findByRole('region', { name: 'Etkilenen ekipler' });
    const rows = within(section('Etkilenen ekipler')).getAllByRole('row').slice(1);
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

  it('"Seçimi kaldır" düğmesi seçimi temizler', async () => {
    const onClear = vi.fn();
    renderWithProviders(<SidePanel service="account" onDepthChange={noop} onClear={onClear} />, {
      client: createFakeClient(),
    });

    fireEvent.click(await within(panel()).findByRole('button', { name: 'Seçimi kaldır' }));
    expect(onClear).toHaveBeenCalledTimes(1);
  });
});
