import { Box, useComputedColorScheme } from '@mantine/core';
import cytoscape, { type Core } from 'cytoscape';
import dagre from 'cytoscape-dagre';
import { useEffect, useRef } from 'react';
import type { GraphResponse, ImpactResponse } from '../../api/types';
import { toElements } from './graphElements';
import { buildImpactHighlight } from './impactHighlight';
import { buildMapStyles } from './mapStyles';

cytoscape.use(dagre);

export interface DependencyMapProps {
  graph: GraphResponse;
  /** Seçili servisin etki analizi; verilirse harita etki moduna geçer, null ise risk modundadır. */
  impact?: ImpactResponse | null;
  /** Düğüme tıklanınca (veya dokunulunca) servis id'si ile çağrılır. */
  onNodeSelect?: (serviceId: string) => void;
  /** Haritanın boş alanına tıklanınca çağrılır (seçimi kaldırmak için). */
  onBackgroundSelect?: () => void;
}

// Bağımlı olan solda, bağımlı olunan sağda: oklar etki yönünün tersini, çağrı yönünü gösterir.
const LAYOUT = { name: 'dagre', rankDir: 'LR', nodeSep: 40, rankSep: 90, padding: 24 } as const;
const FIT_PADDING = 24;
const IMPACT_CLASSES = 'impact-changed impact-direct impact-indirect impact-potential impact-none impact-path';

function applyImpact(cy: Core, graph: GraphResponse, impact: ImpactResponse | null | undefined) {
  cy.batch(() => {
    cy.elements().removeClass(IMPACT_CLASSES);
    if (!impact) return;
    const { nodeRoles, pathEdgeIds } = buildImpactHighlight(impact, graph.edges);
    cy.nodes().forEach((node) => {
      const role = nodeRoles.get(node.id());
      node.addClass(role ? `impact-${role}` : 'impact-none');
    });
    cy.edges().forEach((edge) => {
      edge.addClass(pathEdgeIds.has(edge.id()) ? 'impact-path' : 'impact-none');
    });
  });
}

export function DependencyMap({ graph, impact, onNodeSelect, onBackgroundSelect }: DependencyMapProps) {
  const containerRef = useRef<HTMLDivElement>(null);
  const cyRef = useRef<Core | null>(null);
  const onSelectRef = useRef(onNodeSelect);
  onSelectRef.current = onNodeSelect;
  const onBackgroundRef = useRef(onBackgroundSelect);
  onBackgroundRef.current = onBackgroundSelect;
  const impactRef = useRef(impact);
  impactRef.current = impact;
  const scheme = useComputedColorScheme('light');

  useEffect(() => {
    const cy = cytoscape({
      container: containerRef.current,
      elements: toElements(graph),
      style: buildMapStyles(scheme),
      layout: LAYOUT,
      minZoom: 0.3,
      maxZoom: 2.5,
      wheelSensitivity: 0.3,
    });
    cy.on('tap', 'node', (evt) => onSelectRef.current?.(evt.target.id()));
    cy.on('tap', (evt) => {
      if (evt.target === cy) onBackgroundRef.current?.();
    });
    applyImpact(cy, graph, impactRef.current);
    cyRef.current = cy;

    // Kapsayıcının son boyutu ızgara yerleşimi bitince belli olur; ilk ölçümde ve her boyut
    // değişiminde tuval yeniden boyutlanır ve tüm düğümler etiketleriyle kutuya sığdırılır.
    const observer = new ResizeObserver(() => {
      if (cy.destroyed()) return;
      cy.resize();
      cy.fit(undefined, FIT_PADDING);
    });
    if (containerRef.current) observer.observe(containerRef.current);

    return () => {
      observer.disconnect();
      cy.destroy();
      cyRef.current = null;
    };
    // Tema ve etki değişimi yalnızca stil ve sınıfları günceller (aşağıda); graf değişince harita yeniden kurulur.
  }, [graph]);

  useEffect(() => {
    cyRef.current?.style(buildMapStyles(scheme));
  }, [scheme]);

  useEffect(() => {
    if (cyRef.current) applyImpact(cyRef.current, graph, impact);
  }, [graph, impact]);

  return (
    <Box
      ref={containerRef}
      role="img"
      aria-label={`Bağımlılık haritası: ${graph.nodes.length} servis, ${graph.edges.length} bağımlılık`}
      data-testid="dependency-map"
      h="100%"
    />
  );
}
