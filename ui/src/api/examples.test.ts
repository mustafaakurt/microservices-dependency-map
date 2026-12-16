// docs/api-examples/ örneklerinin sözleşmeye (doküman 5) ve config/ground-truth.yaml'a uyumu.
// JSON importunda tip denetimi literal birlikleri kaçırdığı için alan kümeleri ve değerler burada denetlenir.
import { describe, expect, it } from 'vitest';
import { examples } from './mock';

const { graph, impact, criticality, ingestStatus, ingestStatusInitial, cycles, teams, config, serviceDetail } =
  examples;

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
      // Sözleşme bölüm 3: mesaj sayısı çağrı hacmi sayılmaz; CONSUMES kenarında metrikler ve lastSeen null.
      if (edge.type === 'CONSUMES') {
        expect([edge.callCount, edge.errorRate, edge.p95Ms, edge.lastSeen]).toEqual([null, null, null, null]);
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

  it('endpoint seviyesi impact ve ENDPOINT_NOT_FOUND hatası (D4)', () => {
    const { impactEndpoint, endpointNotFound } = examples;
    expect(keysOf(impactEndpoint)).toEqual(keysOf(impact));
    expect(keysOf(impactEndpoint.summary)).toEqual(keysOf(impact.summary));
    expect(impactEndpoint.granularity).toBe('ENDPOINT');
    expect(impactEndpoint.service).toBe(impact.service);
    // Seçilen endpoint servisin listesinde olmalı; mock modda arayüz bu düğmeden çağırır.
    expect(serviceDetail.endpoints.map((e) => `${e.method} ${e.path}`)).toContain(impactEndpoint.endpoint);
    expect(keysOf(endpointNotFound)).toEqual(['code', 'hint', 'message', 'status']);
    expect(endpointNotFound.code).toBe('ENDPOINT_NOT_FOUND');
  });

  it('service detail (biçim: docs/api-examples/README.md)', () => {
    expect(keysOf(serviceDetail)).toEqual(['contact', 'dependents', 'dependsOn', 'domain', 'endpoints',
      'external', 'metrics', 'name', 'riskLevel', 'riskScore', 'team', 'tier', 'topics']);
    for (const dep of [...serviceDetail.dependsOn, ...serviceDetail.dependents]) {
      expect(keysOf(dep)).toEqual(['class', 'confidence', 'service', 'sources', 'type', 'via']);
      expect(CLASSES).toContain(dep.class);
    }
    for (const ep of serviceDetail.endpoints) {
      expect(keysOf(ep)).toEqual(['callers', 'method', 'path']);
    }
    expect(keysOf(serviceDetail.topics)).toEqual(['consumes', 'publishes']);
    expect(keysOf(serviceDetail.metrics)).toEqual(['callCount', 'errorRate', 'p95Ms']);
    expect(serviceDetail.name).toBe(impact.service);
  });

  it('criticality', () => {
    const expected = ['betweenness', 'callVolume', 'certainImpact', 'external', 'fanIn', 'fanOut', 'inCycle',
      'potentialImpact', 'rank', 'riskLevel', 'riskScore', 'service', 'spofCandidate', 'team', 'tier'].sort();
    criticality.forEach((row, i) => {
      expect(keysOf(row)).toEqual(expected);
      expect(row.rank).toBe(i + 1);
    });
    const scores = criticality.map((r) => r.riskScore);
    expect(scores).toEqual([...scores].sort((a, b) => b - a));
  });

  it('cycles: kenarlar /graph kenarlarıyla aynı', () => {
    for (const cycle of cycles) {
      expect(keysOf(cycle)).toEqual(['edges', 'id', 'services']);
      for (const edge of cycle.edges) {
        expect(cycle.services).toContain(edge.source);
        expect(cycle.services).toContain(edge.target);
        expect(edge).toEqual(graph.edges.find((e) => e.id === edge.id));
      }
    }
  });

  it('teams: /impact teams[] ile aynı ekip aynı iletişimle', () => {
    for (const team of teams) {
      expect(keysOf(team)).toEqual(['contact', 'domains', 'services', 'team']);
    }
    for (const t of impact.teams) {
      expect(teams.find((x) => x.team === t.team)?.contact).toBe(t.contact);
    }
  });

  it('config', () => {
    expect(keysOf(config)).toEqual(['analysis', 'catalog', 'confidence', 'risk']);
    expect(config.analysis.maxDepth).toBe(10);
  });

  it('ingest status', () => {
    expect(['IDLE', 'RUNNING', 'FAILED']).toContain(ingestStatus.state);
    expect(keysOf(ingestStatus).sort()).toEqual(
      ['counts', 'graphReady', 'lastRunAt', 'lastRunDurationMs', 'sources', 'state', 'warnings', 'windowMinutes'],
    );
    expect(ingestStatus.graphReady).toBe(true);
    expect(ingestStatus.counts && keysOf(ingestStatus.counts).sort()).toEqual(['dependsOn', 'edges', 'services']);
    Object.entries(ingestStatus.sources).forEach(([source, state]) => {
      expect(SOURCES).toContain(source);
      expect(['OK', 'FAILED']).toContain(state);
    });
  });

  it('ingest status ilk turdan önce: graf hazır değil, ölçüme bağlı alanlar null', () => {
    expect(keysOf(ingestStatusInitial).sort()).toEqual(keysOf(ingestStatus).sort());
    expect(ingestStatusInitial.graphReady).toBe(false);
    expect(ingestStatusInitial.lastRunAt).toBeNull();
    expect(ingestStatusInitial.lastRunDurationMs).toBeNull();
    expect(ingestStatusInitial.counts).toBeNull();
    expect(ingestStatusInitial.sources).toEqual({});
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

  it('account GET /accounts/{id}/balance etkisi: D4 tablosu, customer yok', () => {
    expect(examples.impactEndpoint.impacted.map((i) => `${i.service}:${i.distance}`)).toEqual(
      ['channel-api:1', 'transfer:1', 'ledger:2', 'notification:3']);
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
    // Üç dosya da aynı ölçümden gerçek uç cevabıyla üretilir (E2); aynı servisin skoru her yerde aynıdır.
    const account = criticality.find((r) => r.service === impact.service);
    expect(impact.summary.riskScore).toBe(graph.nodes.find((n) => n.id === impact.service)?.riskScore);
    expect(impact.summary.riskScore).toBe(account?.riskScore);
    expect(impact.summary.riskLevel).toBe(account?.riskLevel);
  });

  it('yuvarlama: skor ve puanlar 1, ham değerler 3 ondalık (Analiz Kuralları bölüm 5)', () => {
    const decimals = (v: number) => (String(v).split('.')[1] ?? '').length;
    for (const row of criticality) {
      expect(decimals(row.riskScore)).toBeLessThanOrEqual(1);
      expect(decimals(row.betweenness)).toBeLessThanOrEqual(3);
    }
    for (const node of graph.nodes) {
      expect(decimals(node.riskScore)).toBeLessThanOrEqual(1);
    }
    for (const f of impact.riskBreakdown) {
      expect(decimals(f.raw)).toBeLessThanOrEqual(3);
      expect(decimals(f.points)).toBeLessThanOrEqual(1);
    }
  });

  it('criticality: azalan skor, eşitlikte servis adı; dış sistem işaretli', () => {
    const sorted = [...criticality].sort((a, b) => b.riskScore - a.riskScore || a.service.localeCompare(b.service));
    expect(criticality.map((r) => r.service)).toEqual(sorted.map((r) => r.service));
    expect(criticality.filter((r) => r.external).map((r) => r.service)).toEqual(['core-banking']);
  });
});
