import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { renderWithProviders } from '../test/render';
import { MapLegend } from './MapLegend';

const RISK_ITEMS = ['Yüksek risk', 'Orta risk', 'Düşük risk', 'Kesin bağımlılık', 'Potansiyel bağımlılık',
  'Asenkron (Kafka)', 'Döngü üyesi', 'Dış sistem', 'SPOF adayı'];
const IMPACT_ITEMS = ['Değişen servis', 'Doğrudan etki', 'Dolaylı etki', 'Potansiyel etki', 'Etkilenmeyen'];

function items(mode: string): string[] {
  const list = screen.getByRole('list', { name: `Harita lejantı: ${mode}` });
  return within(list).getAllByRole('listitem').map((li) => li.textContent ?? '');
}

describe('MapLegend', () => {
  it('risk modunda yalnızca haritanın risk modundaki görsel anlamlarını listeler', () => {
    renderWithProviders(<MapLegend mode="risk" />);
    expect(items('risk modu')).toEqual(RISK_ITEMS);
  });

  it('etki modunda yalnızca etki sınıflarını listeler', () => {
    renderWithProviders(<MapLegend mode="impact" />);
    expect(items('etki modu')).toEqual(IMPACT_ITEMS);
  });
});
