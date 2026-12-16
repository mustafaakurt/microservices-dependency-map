import { fireEvent, screen, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { ApiRequestError } from '../api/errors';
import { createFakeClient } from '../test/fakeClient';
import { renderWithProviders } from '../test/render';
import { TeamsArea } from './TeamsArea';

const area = () => screen.getByRole('region', { name: 'Ekipler' });
const list = () => screen.getByRole('table', { name: 'Ekipler ve servisleri' });
const rowOf = (team: string) =>
  within(list()).getAllByRole('row').find((row) => row.getAttribute('data-team') === team)!;

function renderArea(overrides: Parameters<typeof createFakeClient>[0] = {}, props: Partial<Parameters<typeof TeamsArea>[0]> = {}) {
  const onTeamToggle = vi.fn();
  const onSelect = vi.fn();
  const client = createFakeClient(overrides);
  renderWithProviders(
    <TeamsArea highlightedTeam={null} onTeamToggle={onTeamToggle} onSelect={onSelect} {...props} />,
    { client },
  );
  return { client, onTeamToggle, onSelect };
}

describe('TeamsArea', () => {
  it('yüklenirken durum mesajı gösterir, sonra tüm ekipleri listeler', async () => {
    renderArea();

    expect(within(area()).getByRole('status')).toHaveTextContent('yükleniyor');
    await screen.findByRole('table', { name: 'Ekipler ve servisleri' });
    // Başlık satırı + 6 ekip
    expect(within(list()).getAllByRole('row')).toHaveLength(7);
  });

  it('her ekip için ad, iletişim, domain, servisler ve en yüksek risk gösterilir', async () => {
    renderArea();
    await screen.findByRole('table', { name: 'Ekipler ve servisleri' });

    const hesap = rowOf('Hesap Ekibi');
    expect(hesap).toHaveTextContent('Hesap Ekibi');
    expect(hesap).toHaveTextContent('#hesap-ekibi');
    expect(hesap).toHaveTextContent('Hesaplar');
    for (const service of ['account', 'core-banking', 'ledger']) {
      expect(within(hesap).getByRole('button', { name: `${service} servisini seç` })).toBeInTheDocument();
    }
    expect(hesap).toHaveTextContent('Yüksek risk');
    expect(rowOf('Kanallar Ekibi')).toHaveTextContent('Düşük risk');
    expect(rowOf('Müşteri Ekibi')).toHaveTextContent('Orta risk');
  });

  it('kritiklik alınamazsa ekipler yine listelenir, risk "bilinmiyor" görünür', async () => {
    renderArea({ getCriticality: vi.fn().mockRejectedValue(new Error('kapalı')) });
    await screen.findByRole('table', { name: 'Ekipler ve servisleri' });

    expect(within(rowOf('Hesap Ekibi')).getByLabelText('Risk bilinmiyor')).toBeInTheDocument();
  });

  it('ekip satırına tıklama ve Enter ekip vurgusunu ister', async () => {
    const { onTeamToggle } = renderArea();
    await screen.findByRole('table', { name: 'Ekipler ve servisleri' });

    fireEvent.click(rowOf('Hesap Ekibi'));
    expect(onTeamToggle).toHaveBeenLastCalledWith(expect.objectContaining({ team: 'Hesap Ekibi' }));

    fireEvent.keyDown(rowOf('Risk Ekibi'), { key: 'Enter' });
    expect(onTeamToggle).toHaveBeenLastCalledWith(expect.objectContaining({ team: 'Risk Ekibi' }));
  });

  it('vurgulu ekip satırı aria-selected ile işaretlenir (F4 satırlarıyla aynı)', async () => {
    renderArea({}, { highlightedTeam: 'Hesap Ekibi' });
    await screen.findByRole('table', { name: 'Ekipler ve servisleri' });

    expect(rowOf('Hesap Ekibi')).toHaveAttribute('aria-selected', 'true');
    expect(rowOf('Risk Ekibi')).toHaveAttribute('aria-selected', 'false');
  });

  it('servis adına tıklama servisi seçer, ekip vurgusunu istemez', async () => {
    const { onSelect, onTeamToggle } = renderArea();
    await screen.findByRole('table', { name: 'Ekipler ve servisleri' });

    fireEvent.click(within(rowOf('Hesap Ekibi')).getByRole('button', { name: 'ledger servisini seç' }));

    expect(onSelect).toHaveBeenCalledWith('ledger');
    expect(onTeamToggle).not.toHaveBeenCalled();
  });

  it('hata durumunda code, message ve hint gösterir; sayfa çökmez', async () => {
    renderArea({
      getTeams: vi.fn().mockRejectedValue(
        new ApiRequestError({ status: 503, code: 'GRAPH_NOT_READY', message: 'Grafta henüz servis yok', hint: 'Turu bekleyin' }),
      ),
    });

    const alert = await within(area()).findByRole('alert');
    expect(alert).toHaveTextContent('GRAPH_NOT_READY');
    expect(alert).toHaveTextContent('Grafta henüz servis yok');
    expect(alert).toHaveTextContent('Turu bekleyin');
  });

  it('boş listede açıklama gösterir', async () => {
    renderArea({ getTeams: vi.fn().mockResolvedValue([]) });

    expect(await within(area()).findByText('Katalogda ekip yok.')).toBeInTheDocument();
  });
});
