import { screen, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { ApiRequestError } from '../api/errors';
import { createFakeClient } from '../test/fakeClient';
import { renderWithProviders } from '../test/render';
import { CriticalityArea } from './CriticalityArea';

const area = () => screen.getByRole('region', { name: 'Kritiklik tablosu' });

describe('CriticalityArea', () => {
  it('yüklenirken durum mesajı gösterir, sonra tabloyu doldurur', async () => {
    renderWithProviders(<CriticalityArea selected={null} onSelect={() => {}} />, { client: createFakeClient() });

    expect(within(area()).getByRole('status')).toHaveTextContent('yükleniyor');
    expect(await within(area()).findByRole('table', { name: 'Kritiklik sıralaması' })).toBeInTheDocument();
    expect(within(area()).getAllByRole('row')).toHaveLength(9);
  });

  it('hata durumunda code, message ve hint gösterir; sayfa çökmez', async () => {
    const client = createFakeClient({
      getCriticality: vi.fn().mockRejectedValue(
        new ApiRequestError({ status: 503, code: 'GRAPH_NOT_READY', message: 'Grafta henüz servis yok', hint: 'Turu bekleyin' }),
      ),
    });
    renderWithProviders(<CriticalityArea selected={null} onSelect={() => {}} />, { client });

    const alert = await within(area()).findByRole('alert');
    expect(alert).toHaveTextContent('GRAPH_NOT_READY');
    expect(alert).toHaveTextContent('Grafta henüz servis yok');
    expect(alert).toHaveTextContent('Turu bekleyin');
  });

  it('boş listede açıklama gösterir', async () => {
    const client = createFakeClient({ getCriticality: vi.fn().mockResolvedValue([]) });
    renderWithProviders(<CriticalityArea selected={null} onSelect={() => {}} />, { client });

    expect(await within(area()).findByText('Sıralanacak servis yok.')).toBeInTheDocument();
  });

  it('/cycles alınamasa da tablo gösterilir (döngü rozeti inCycle alanından gelir)', async () => {
    const client = createFakeClient({ getCycles: vi.fn().mockRejectedValue(new Error('kapalı')) });
    renderWithProviders(<CriticalityArea selected={null} onSelect={() => {}} />, { client });

    expect(await within(area()).findByRole('table', { name: 'Kritiklik sıralaması' })).toBeInTheDocument();
    expect(within(area()).getAllByText('Döngü').length).toBeGreaterThan(0);
  });
});
