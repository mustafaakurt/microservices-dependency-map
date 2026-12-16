import type { ImpactedService, ImpactResponse } from '../../api/types';

export type ImpactRole = 'changed' | 'direct' | 'indirect' | 'potential';

export interface ImpactHighlight {
  /** Etki alanındaki düğümler; listede olmayan düğüm etkilenmemiştir. */
  nodeRoles: Map<string, ImpactRole>;
  /** Etkilenenlerin değişen servise ulaştığı yollardaki DEPENDS_ON kenarları. */
  pathEdgeIds: Set<string>;
}

type EdgeRef = { id: string; source: string; target: string };

/** Sınıf mesafeden önce gelir: zincirde güveni düşük bir kenar varsa etki her mesafede potansiyeldir. */
export function impactRoleOf(row: Pick<ImpactedService, 'distance' | 'class'>): Exclude<ImpactRole, 'changed'> {
  if (row.class === 'POTANSIYEL') return 'potential';
  return row.distance <= 1 ? 'direct' : 'indirect';
}

/**
 * GET /impact yanıtını harita vurgusuna çevirir. `path` etkilenenden değişen servise doğrudur
 * ve ardışık her çift bir DEPENDS_ON kenarıdır (bağımlı -> bağımlı olunan).
 */
export function buildImpactHighlight(impact: ImpactResponse, edges: readonly EdgeRef[]): ImpactHighlight {
  const edgeIdByPair = new Map(edges.map((e) => [`${e.source}\u0000${e.target}`, e.id]));

  const nodeRoles = new Map<string, ImpactRole>([[impact.service, 'changed']]);
  const pathEdgeIds = new Set<string>();

  for (const row of impact.impacted) {
    nodeRoles.set(row.service, impactRoleOf(row));
    for (let i = 0; i + 1 < row.path.length; i++) {
      const id = edgeIdByPair.get(`${row.path[i]}\u0000${row.path[i + 1]}`);
      if (id !== undefined) pathEdgeIds.add(id);
    }
  }

  return { nodeRoles, pathEdgeIds };
}
