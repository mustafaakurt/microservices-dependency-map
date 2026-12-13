import { describe, expect, it } from 'vitest';
import { examples } from '../../api/mock';
import type { GraphEdge, GraphResponse } from '../../api/types';
import { toElements, type MapEdgeData, type MapNodeData } from './graphElements';

const graph = examples.graph;

function split(g: GraphResponse) {
  const elements = toElements(g);
  const nodes = elements.filter((e) => e.group === 'nodes');
  const edges = elements.filter((e) => e.group === 'edges');
  return { nodes, edges };
}

const edgeOf = (g: GraphResponse, id: string) => {
  const el = split(g).edges.find((e) => e.data.id === id);
  if (!el) throw new Error(`kenar yok: ${id}`);
  return el as { data: MapEdgeData; classes: string };
};

const nodeOf = (g: GraphResponse, id: string) => {
  const el = split(g).nodes.find((e) => e.data.id === id);
  if (!el) throw new Error(`düğüm yok: ${id}`);
  return el as { data: MapNodeData; classes: string };
};

const classList = (el: { classes: string }) => el.classes.split(' ').filter(Boolean);

describe('toElements (GET /graph -> Cytoscape)', () => {
  it('mock grafın tüm düğüm ve kenarlarını taşır', () => {
    const { nodes, edges } = split(graph);
    expect(nodes).toHaveLength(8);
    expect(edges).toHaveLength(12);
  });

  it('döngüdeki iki servis birbirine iki yönlü kenarla bağlı görünür', () => {
    const ab = edgeOf(graph, 'account->customer').data;
    const ba = edgeOf(graph, 'customer->account').data;
    expect([ab.source, ab.target]).toEqual(['account', 'customer']);
    expect([ba.source, ba.target]).toEqual(['customer', 'account']);
  });

  it('iki döngü kümesinin tüm üyelerinde inCycle var, diğerlerinde yok', () => {
    const members = ['account', 'customer', 'transfer', 'notification', 'ledger'];
    for (const id of members) {
      expect(nodeOf(graph, id).data.inCycle).toBe(true);
      expect(classList(nodeOf(graph, id))).toContain('cycle');
    }
    for (const id of ['channel-api', 'fraud', 'core-banking']) {
      expect(classList(nodeOf(graph, id))).not.toContain('cycle');
    }
  });

  it('dış sistem ayrı sınıfla, servis kendi sınıfıyla işaretlenir', () => {
    expect(classList(nodeOf(graph, 'core-banking'))).toContain('external');
    expect(classList(nodeOf(graph, 'account'))).toContain('service');
    expect(classList(nodeOf(graph, 'account'))).not.toContain('external');
  });

  it('tier, riskLevel ve spofCandidate düğüm verisinde kalır', () => {
    expect(nodeOf(graph, 'account').data).toMatchObject({ tier: 1, riskLevel: 'YUKSEK', spofCandidate: true });
    expect(nodeOf(graph, 'notification').data).toMatchObject({ tier: 3, riskLevel: 'DUSUK' });
  });

  it('güven ve kesinlik kenar verisine taşınır', () => {
    expect(edgeOf(graph, 'transfer->notification').data).toMatchObject({ confidence: 3, dependencyClass: 'POTANSIYEL' });
    // Güven ölçümden gelir (graph.json gerçek uç cevabı); burada yalnızca taşınması sınanır.
    const source = graph.edges.find((e) => e.id === 'transfer->account');
    expect(source?.class).toBe('KESIN');
    expect(edgeOf(graph, 'transfer->account').data).toMatchObject({ confidence: source?.confidence, dependencyClass: 'KESIN' });
  });

  it('via listesi doğru taşınır; etiket önek olmadan topic adıdır', () => {
    const e = edgeOf(graph, 'ledger->transfer');
    expect(e.data.via).toEqual(['kafka:transfer.completed']);
    expect(e.data.viaLabel).toBe('transfer.completed');
    expect(classList(e)).toContain('async');
    expect(edgeOf(graph, 'transfer->account').data.via).toEqual([]);
    expect(edgeOf(graph, 'transfer->account').data.viaLabel).toBe('');
  });

  it('asenkron kenar yalnızca type === CONSUMES ile tanınır', () => {
    for (const { data, classes } of split(graph).edges as { data: MapEdgeData; classes: string }[]) {
      const isConsumes = graph.edges.find((g) => g.id === data.id)?.type === 'CONSUMES';
      expect(classes.split(' ').includes('async')).toBe(isConsumes);
    }
  });

  it('POTANSIYEL bir CONSUMES kenarı hem potansiyel hem asenkron işaretlenir', () => {
    // Sentetik vaka: mock grafta potansiyel Kafka kenarı yok.
    const base = graph.edges.find((e) => e.id === 'ledger->transfer') as GraphEdge;
    const weak: GraphEdge = { ...base, id: 'weak', confidence: 4, class: 'POTANSIYEL', sources: ['STATIC'],
      via: ['kafka:a.topic', 'kafka:b.topic'], callCount: null, errorRate: null, p95Ms: null, lastSeen: null };
    const e = edgeOf({ ...graph, edges: [weak] }, 'weak');
    expect(classList(e)).toEqual(expect.arrayContaining(['potansiyel', 'async']));
    expect(e.data.viaLabel).toBe('a.topic, b.topic');
  });
});
