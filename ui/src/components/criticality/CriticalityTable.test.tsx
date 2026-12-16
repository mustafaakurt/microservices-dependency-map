import { fireEvent, screen, within } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { examples } from '../../api/mock';
import type { CriticalityRow } from '../../api/types';
import { renderWithProviders } from '../../test/render';
import { CriticalityTable } from './CriticalityTable';

const rows = examples.criticality;

function renderTable(props: Partial<Parameters<typeof CriticalityTable>[0]> = {}) {
  const onSelect = vi.fn();
  const result = renderWithProviders(
    <CriticalityTable rows={rows} cycles={examples.cycles} selected={null} onSelect={onSelect} {...props} />,
  );
  return { ...result, onSelect };
}

/** Gövde satırlarındaki servis adları, görünen sırayla. */
function serviceOrder(): string[] {
  const table = screen.getByRole('table', { name: 'Kritiklik sıralaması' });
  const bodyRows = within(table).getAllByRole('row').slice(1);
  return bodyRows.map((row) => row.getAttribute('data-service') ?? '');
}

const rowOf = (service: string) =>
  screen.getAllByRole('row').find((row) => row.getAttribute('data-service') === service)!;

describe('CriticalityTable', () => {
  it('riskScore azalan sıralı açılır, account birinci', () => {
    renderTable();

    expect(serviceOrder()).toEqual([
      'account', 'customer', 'transfer', 'fraud', 'core-banking', 'ledger', 'channel-api', 'notification',
    ]);
    expect(screen.getByRole('columnheader', { name: /Risk/ })).toHaveAttribute('aria-sort', 'descending');
  });

  it('eşit skorda servis adına göre sıralar (API sırası ne olursa olsun)', () => {
    const tie: CriticalityRow[] = [
      { ...rows[0]!, service: 'zeta', riskScore: 50, rank: 1 },
      { ...rows[0]!, service: 'alfa', riskScore: 50, rank: 2 },
      { ...rows[0]!, service: 'orta', riskScore: 70, rank: 3 },
    ];
    renderTable({ rows: tie });

    expect(serviceOrder()).toEqual(['orta', 'alfa', 'zeta']);
  });

  it('sütun başlığıyla sıralama değişir', () => {
    renderTable();

    fireEvent.click(screen.getByRole('button', { name: /Servis/ }));
    expect(serviceOrder()[0]).toBe('account');
    expect(serviceOrder()[1]).toBe('channel-api');
    expect(screen.getByRole('columnheader', { name: /Servis/ })).toHaveAttribute('aria-sort', 'ascending');

    fireEvent.click(screen.getByRole('button', { name: /Potansiyel etki/ }));
    expect(serviceOrder()[0]).toBe('notification');
  });

  it('varsayılan sütunlar görünür, fanOut, betweenness ve callVolume yalnızca ayrıntı modunda', () => {
    const { rerender } = renderTable();

    for (const name of ['Sıra', 'Servis', 'Risk', 'Kesin etki', 'Potansiyel etki', 'Fan-in', 'Ekip', 'İşaretler']) {
      expect(screen.getByRole('columnheader', { name: new RegExp(name) })).toBeInTheDocument();
    }
    expect(screen.queryByRole('columnheader', { name: /Fan-out/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('columnheader', { name: /Aracılık/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('columnheader', { name: /Çağrı hacmi/ })).not.toBeInTheDocument();

    rerender(
      <CriticalityTable rows={rows} cycles={examples.cycles} selected={null} onSelect={() => {}} showDetails />,
    );

    expect(screen.getByRole('columnheader', { name: /Fan-out/ })).toBeInTheDocument();
    expect(screen.getByRole('columnheader', { name: /Aracılık/ })).toBeInTheDocument();
    expect(screen.getByRole('columnheader', { name: /Çağrı hacmi/ })).toBeInTheDocument();
  });

  it('risk skoru ve seviyesi gösterilir', () => {
    renderTable();

    const account = rowOf('account');
    expect(within(account).getByText('71,3')).toBeInTheDocument();
    expect(within(account).getByText('Yüksek risk')).toBeInTheDocument();
  });

  it('SPOF, döngü ve dış sistem işaretleri görünür', () => {
    renderTable();

    expect(within(rowOf('account')).getByText('SPOF adayı')).toBeInTheDocument();
    expect(within(rowOf('account')).getByText('Döngü')).toBeInTheDocument();
    expect(within(rowOf('core-banking')).getByText('Dış sistem')).toBeInTheDocument();
    expect(within(rowOf('core-banking')).queryByText('SPOF adayı')).not.toBeInTheDocument();
    expect(within(rowOf('fraud')).queryByText('Döngü')).not.toBeInTheDocument();
  });

  it('döngü rozeti /cycles verisinden döngünün üyelerini söyler', () => {
    renderTable();

    expect(within(rowOf('account')).getByText('Döngü').closest('.mantine-Badge-root')).toHaveAttribute(
      'title',
      expect.stringContaining('account, customer'),
    );
  });

  it('satıra tıklayınca ve klavyeyle (Enter, boşluk) servis seçilir', () => {
    const { onSelect } = renderTable();

    fireEvent.click(rowOf('ledger'));
    expect(onSelect).toHaveBeenLastCalledWith('ledger');

    fireEvent.keyDown(rowOf('fraud'), { key: 'Enter' });
    expect(onSelect).toHaveBeenLastCalledWith('fraud');

    fireEvent.keyDown(rowOf('customer'), { key: ' ' });
    expect(onSelect).toHaveBeenLastCalledWith('customer');
    expect(rowOf('customer')).toHaveAttribute('tabindex', '0');
  });

  describe('seçim', () => {
    const original = Element.prototype.scrollIntoView;
    afterEach(() => {
      Element.prototype.scrollIntoView = original;
    });

    it('seçili servisin satırı aria-selected taşır ve görünür alana kaydırılır', () => {
      const scrollIntoView = vi.fn();
      Element.prototype.scrollIntoView = scrollIntoView;
      const { rerender } = renderTable({ selected: null });
      expect(rowOf('ledger')).toHaveAttribute('aria-selected', 'false');

      rerender(<CriticalityTable rows={rows} cycles={examples.cycles} selected="ledger" onSelect={() => {}} />);

      expect(rowOf('ledger')).toHaveAttribute('aria-selected', 'true');
      expect(rowOf('account')).toHaveAttribute('aria-selected', 'false');
      expect(scrollIntoView).toHaveBeenCalledTimes(1);
      expect(scrollIntoView.mock.contexts[0]).toBe(rowOf('ledger'));
    });
  });
});
