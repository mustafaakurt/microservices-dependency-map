// docs/api-examples/ örneklerinin sözleşmeye (doküman 5) ve config/ground-truth.yaml'a uyumu.
// JSON importunda tip denetimi literal birlikleri kaçırdığı için alan kümeleri ve değerler burada denetlenir.
import { describe, expect, it } from 'vitest';
import { examples } from './mock';

const { graph, impact, criticality, ingestStatus } = examples;

const RISK_LEVELS = ['YUKSEK', 'ORTA', 'DUSUK'];
const CLASSES = ['KESIN', 'POTANSIYEL'];
const SOURCES = ['TRACE', 'STATIC', 'MANUAL'];

function keysOf(value: object): string[] {
  return Object.keys(value).sort();
}

describe('örnekler sözleşme alanlarını birebir taşır', () => {
  it('graph düğümleri', () => {
    const expected = ['domain', 'external', 'id', 'inCycle', 'label', 'riskLevel', 'riskScore',
      'spofCandidate', 'team', 'tier', 'type'].sort();
    for (const node of graph.nodes) {
      expect(keysOf(node)).toEqual(expected);
      expect(RISK_LEVELS).toContain(node.riskLevel);
    }
  });

  it('graph kenarları (via yalnızca CONSUMES kenarlarında dolu liste, diğerlerinde null)', () => {
    const expected = ['callCount', 'class', 'confidence', 'errorRate', 'id', 'lastSeen', 'p95Ms',
      'source', 'sources', 'target', 'type', 'via'].sort();
    for (const edge of graph.edges) {
      expect(keysOf(edge)).toEqual(expected);
      if (edge.type === 'CONSUMES') {
        expect(edge.via?.length).toBeGreaterThan(0);
        edge.via?.forEach((v) => expect(v).toMatch(/^kafka:/));
      } else {
        expect(edge.via).toBeNull();
      }
      if (!edge.sources.includes('TRACE')) {
        expect([edge.callCount, edge.errorRate, edge.p95Ms]).toEqual([null, null, null]);
      }
      expect(CLASSES).toContain(edge.class);
      edge.sources.forEach((s) => expect(SOURCES).toContain(s));
      expect(edge.class).toBe(edge.confidence >= 7 ? 'KESIN' : 'POTANSIYEL');
    }
  });

  it('impact', () => {
    expect(keysOf(impact)).toEqual(['depth', 'endpoint', 'generatedAt', 'granularity', 'impacted',
      'riskBreakdown', 'service', 'summary', 'teams', 'warnings']);
    expect(keysOf(impact.summary)).toEqual(['certainCount', 'impactedTeams', 'inCycle',
      'potentialCount', 'riskLevel', 'riskScore', 'spofCandidate', 'truncated']);
    for (const row of impact.impacted) {
      expect(keysOf(row)).toEqual(['class', 'contact', 'distance', 'domain', 'path', 'service',
        'strength', 'team', 'tier']);
      expect(row.class).toBe(row.strength >= 7 ? 'KESIN' : 'POTANSIYEL');
    }
  });

  it('criticality', () => {
    const expected = ['betweenness', 'callVolume', 'certainImpact', 'fanIn', 'fanOut', 'inCycle',
      'potentialImpact', 'rank', 'riskLevel', 'riskScore', 'service', 'spofCandidate', 'team', 'tier'].sort();
    criticality.forEach((row, i) => {
      expect(keysOf(row)).toEqual(expected);
      expect(row.rank).toBe(i + 1);
    });
    const scores = criticality.map((r) => r.riskScore);
    expect(scores).toEqual([...scores].sort((a, b) => b - a));
  });

  it('ingest status', () => {
    expect(['IDLE', 'RUNNING', 'FAILED']).toContain(ingestStatus.state);
  });
});

describe('örnekler test ortamıyla tutarlı (ground-truth.yaml)', () => {
  const edge = (source: string, target: string) =>
    graph.edges.find((e) => e.source === source && e.target === target);

  it('8 servis ve 12 türetilmiş DEPENDS_ON kenarı; Kafka yönü tüketici -> üretici', () => {
    expect(graph.nodes).toHaveLength(8);
    expect(graph.edges).toHaveLength(12);
    expect(edge('ledger', 'transfer')?.via).toEqual(['kafka:transfer.completed']);
    expect(edge('notification', 'ledger')?.via).toEqual(['kafka:ledger.posted']);
  });

  it('#9 yalnızca STATIC, güven 3, POTANSIYEL; #14 core-banking dış sistem', () => {
    expect(edge('transfer', 'notification')).toMatchObject({ sources: ['STATIC'], confidence: 3, class: 'POTANSIYEL' });
    expect(edge('ledger', 'core-banking')?.sources).toEqual(['MANUAL']);
    expect(graph.nodes.filter((n) => n.external).map((n) => n.id)).toEqual(['core-banking']);
  });

  it('döngü üyeleri ve SPOF adayları', () => {
    const inCycle = graph.nodes.filter((n) => n.inCycle).map((n) => n.id).sort();
    expect(inCycle).toEqual(['account', 'customer', 'ledger', 'notification', 'transfer']);
    const spof = graph.nodes.filter((n) => n.spofCandidate).map((n) => n.id).sort();
    expect(spof).toEqual(['account', 'customer']);
  });

  it('account etkisi: 6 kesin, ground-truth mesafeleri', () => {
    const actual = Object.fromEntries(impact.impacted.map((r) => [r.service, [r.distance, r.class]]));
    expect(actual).toEqual({
      'channel-api': [1, 'KESIN'], transfer: [1, 'KESIN'], customer: [1, 'KESIN'],
      fraud: [2, 'KESIN'], ledger: [2, 'KESIN'], notification: [3, 'KESIN'],
    });
    expect(impact.summary).toMatchObject({ certainCount: 6, potentialCount: 0, spofCandidate: true, inCycle: true });
    expect(impact.summary.impactedTeams).toBe(impact.teams.length);
  });

  it('criticality ground-truth etki sayılarıyla uyumlu', () => {
    const counts = Object.fromEntries(criticality.map((r) => [r.service, [r.certainImpact, r.potentialImpact]]));
    expect(counts).toMatchObject({
      account: [6, 0], customer: [6, 0], transfer: [3, 0], ledger: [1, 2], notification: [0, 3],
    });
  });

  it('servis değerleri dosyalar arasında aynı', () => {
    for (const row of criticality) {
      const node = graph.nodes.find((n) => n.id === row.service);
      expect(node).toMatchObject({ riskScore: row.riskScore, riskLevel: row.riskLevel, tier: row.tier,
        team: row.team, inCycle: row.inCycle, spofCandidate: row.spofCandidate });
    }
    // TODO(E2, #23): impact.json E1'de gerçek uç cevabından üretildi; graph.json ve criticality.json hâlâ
    // elle yazılmış örnek. E2'de onlar da gerçek cevaptan üretilince impact, graph ve criticality arasındaki
    // riskScore tutarlılık kontrolünü geri ekle.
  });
});
