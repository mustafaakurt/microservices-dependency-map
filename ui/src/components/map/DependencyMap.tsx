import { Box, useComputedColorScheme } from '@mantine/core';
import cytoscape, { type Core } from 'cytoscape';
import dagre from 'cytoscape-dagre';
import { useEffect, useRef } from 'react';
import type { GraphResponse } from '../../api/types';
import { toElements } from './graphElements';
import { buildMapStyles } from './mapStyles';

cytoscape.use(dagre);

export interface DependencyMapProps {
  graph: GraphResponse;
  /** Düğüme tıklanınca (veya dokunulunca) servis id'si ile çağrılır. */
  onNodeSelect?: (serviceId: string) => void;
}

// Bağımlı olan solda, bağımlı olunan sağda: oklar etki yönünün tersini, çağrı yönünü gösterir.
const LAYOUT = { name: 'dagre', rankDir: 'LR', nodeSep: 40, rankSep: 90, padding: 24 } as const;

export function DependencyMap({ graph, onNodeSelect }: DependencyMapProps) {
  const containerRef = useRef<HTMLDivElement>(null);
  const cyRef = useRef<Core | null>(null);
  const onSelectRef = useRef(onNodeSelect);
  onSelectRef.current = onNodeSelect;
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
    cyRef.current = cy;
    return () => {
      cy.destroy();
      cyRef.current = null;
    };
    // Tema değişimi yalnızca stili günceller (aşağıda); graf değişince harita yeniden kurulur.
  }, [graph]);

  useEffect(() => {
    cyRef.current?.style(buildMapStyles(scheme));
  }, [scheme]);

  return (
    <Box
      ref={containerRef}
      role="img"
      aria-label={`Bağımlılık haritası: ${graph.nodes.length} servis, ${graph.edges.length} bağımlılık`}
      data-testid="dependency-map"
      h="100%"
      mih={420}
    />
  );
}
