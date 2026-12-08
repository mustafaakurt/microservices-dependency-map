import type { ElementDefinition } from 'cytoscape';
import type { DependencyClass, GraphResponse, RiskLevel } from '../../api/types';

export interface MapNodeData {
  id: string;
  label: string;
  tier: number;
  external: boolean;
  riskLevel: RiskLevel;
  inCycle: boolean;
  spofCandidate: boolean;
}

export interface MapEdgeData {
  id: string;
  source: string;
  target: string;
  confidence: number;
  dependencyClass: DependencyClass;
  via: string[];
  /** Haritada gösterilen topic adları, "kafka:" gibi kaynak öneki olmadan. */
  viaLabel: string;
}

const topicName = (key: string) => key.slice(key.indexOf(':') + 1);

/** GET /graph yanıtını Cytoscape elemanlarına çevirir; stil seçicileri sınıf ve veri alanlarını kullanır. */
export function toElements(graph: GraphResponse): ElementDefinition[] {
  const nodes: ElementDefinition[] = graph.nodes.map((n) => {
    const data: MapNodeData = {
      id: n.id, label: n.label, tier: n.tier, external: n.external,
      riskLevel: n.riskLevel, inCycle: n.inCycle, spofCandidate: n.spofCandidate,
    };
    const classes = [n.external ? 'external' : 'service', n.inCycle ? 'cycle' : ''];
    return { group: 'nodes', data, classes: classes.filter(Boolean).join(' ') };
  });

  const edges: ElementDefinition[] = graph.edges.map((e) => {
    const via = e.via ?? [];
    const data: MapEdgeData = {
      id: e.id, source: e.source, target: e.target, confidence: e.confidence,
      dependencyClass: e.class, via, viaLabel: via.map(topicName).join(', '),
    };
    const classes = [e.class === 'KESIN' ? 'kesin' : 'potansiyel', e.type === 'CONSUMES' ? 'async' : ''];
    return { group: 'edges', data, classes: classes.filter(Boolean).join(' ') };
  });

  return [...nodes, ...edges];
}
