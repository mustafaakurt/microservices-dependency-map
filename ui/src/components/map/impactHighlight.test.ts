// Beklenen değerler: Test Ortamı Tasarımı bölüm 4 (Beklenen Etki Sonuçları) ve config/ground-truth.yaml.
import { describe, expect, it } from 'vitest';
import { examples } from '../../api/mock';
import { notificationImpact } from '../../test/fixtures';
import { buildImpactHighlight, impactRoleOf } from './impactHighlight';

const { graph, impact } = examples;

describe('impactRoleOf', () => {
  it('mesafe 1 ve KESIN doğrudan, mesafe 2+ ve KESIN dolaylı', () => {
    expect(impactRoleOf({ distance: 1, class: 'KESIN' })).toBe('direct');
    expect(impactRoleOf({ distance: 2, class: 'KESIN' })).toBe('indirect');
    expect(impactRoleOf({ distance: 4, class: 'KESIN' })).toBe('indirect');
  });

  it('POTANSIYEL mesafeden bağımsız olarak potansiyeldir', () => {
    expect(impactRoleOf({ distance: 1, class: 'POTANSIYEL' })).toBe('potential');
    expect(impactRoleOf({ distance: 3, class: 'POTANSIYEL' })).toBe('potential');
  });
});

describe('buildImpactHighlight', () => {
  it('account: 3 doğrudan, 3 dolaylı, 6 servis boyanır; değişen servis ayrı işaretlenir', () => {
    const h = buildImpactHighlight(impact, graph.edges);

    expect(Object.fromEntries(h.nodeRoles)).toEqual({
      account: 'changed',
      'channel-api': 'direct', customer: 'direct', transfer: 'direct',
      fraud: 'indirect', ledger: 'indirect', notification: 'indirect',
    });
    expect(h.nodeRoles.has('core-banking')).toBe(false);
  });

  it('account: yol üzerindeki kenarlar vurgulanır, yol dışındakiler vurgulanmaz', () => {
    const h = buildImpactHighlight(impact, graph.edges);

    // notification -> ledger -> transfer -> account zinciri (Kafka üzerinden).
    expect(h.pathEdgeIds).toContain('notification->ledger');
    expect(h.pathEdgeIds).toContain('ledger->transfer');
    expect(h.pathEdgeIds).toContain('transfer->account');
    expect(h.pathEdgeIds).toContain('fraud->customer');
    // core-banking etkilenmez; #9 account'un hiçbir yolunda yok.
    expect(h.pathEdgeIds).not.toContain('ledger->core-banking');
    expect(h.pathEdgeIds).not.toContain('transfer->notification');
  });

  it('notification: tüm etkilenenler potansiyel, #9 kenarı yolda', () => {
    const h = buildImpactHighlight(notificationImpact, graph.edges);

    expect(Object.fromEntries(h.nodeRoles)).toEqual({
      notification: 'changed',
      transfer: 'potential', 'channel-api': 'potential', ledger: 'potential',
    });
    expect(h.pathEdgeIds).toContain('transfer->notification');
    expect(h.pathEdgeIds).toContain('channel-api->transfer');
    expect(h.pathEdgeIds).toContain('ledger->transfer');
  });

  it('grafta karşılığı olmayan yol adımı atlanır, hata vermez', () => {
    const h = buildImpactHighlight(
      { ...impact, impacted: [{ ...impact.impacted[0]!, path: ['yok', 'account'] }] },
      graph.edges,
    );
    expect(h.pathEdgeIds.size).toBe(0);
  });
});
