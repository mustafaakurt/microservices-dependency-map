import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { App } from './App';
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
