import { Box, useComputedColorScheme } from '@mantine/core';
import cytoscape, { type Core, type ElementDefinition } from 'cytoscape';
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
  /** Vurgulanan ekibin servisleri; verilirse diğer düğümler soluklaşır. Etki modu varken yok sayılır. */
  teamServices?: ReadonlySet<string> | null;
}

// Bağımlı olan solda, bağımlı olunan sağda: oklar etki yönünün tersini, çağrı yönünü gösterir.
const LAYOUT = { name: 'dagre', rankDir: 'LR', nodeSep: 40, rankSep: 90, padding: 24 } as const;
const FIT_PADDING = 24;
const IMPACT_CLASSES = 'impact-changed impact-direct impact-indirect impact-potential impact-none impact-path';
const TEAM_CLASSES = 'team-member team-none';

/**
 * Haritayı yeni GET /graph yanıtına eşitler: kalkan elemanları siler, yenileri ekler, kalanların
 * verisini ve sınıflarını yerinde günceller. Düğüm kümesi değiştiyse true döner (yerleşim gerekir).
 */
export function syncElements(cy: Core, graph: GraphResponse): boolean {
  const next = toElements(graph);
  const nextIds = new Set(next.map((def) => String(def.data.id)));
  let nodesChanged = false;

  cy.batch(() => {
    cy.elements().forEach((el) => {
      if (el.removed() || nextIds.has(el.id())) return;
      if (el.isNode()) nodesChanged = true;
      el.remove();
    });

    const added: ElementDefinition[] = [];
    for (const def of next) {
      const existing = cy.getElementById(String(def.data.id));
      if (existing.empty()) {
        added.push(def);
        if (def.group === 'nodes') nodesChanged = true;
        continue;
      }
      // Kimlik ve uçlar değişmez (kenar kimliği kaynak->hedef'tir); geri kalan alanlar güncellenir.
      const { id: _id, source: _source, target: _target, ...rest } = def.data;
      existing.data(rest);
      existing.classes(def.classes ?? '');
    }
    cy.add(added);
  });

  return nodesChanged;
}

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

/** Ekip vurgusu: üyeler risk görünümünü korur, diğer düğümler ve ekibin içinde kalmayan kenarlar soluklaşır. */
function applyTeam(cy: Core, teamServices: ReadonlySet<string> | null | undefined) {
  cy.batch(() => {
    cy.elements().removeClass(TEAM_CLASSES);
    if (!teamServices) return;
    cy.nodes().forEach((node) => {
      node.addClass(teamServices.has(node.id()) ? 'team-member' : 'team-none');
    });
    cy.edges().forEach((edge) => {
      if (!(teamServices.has(edge.source().id()) && teamServices.has(edge.target().id()))) edge.addClass('team-none');
    });
  });
}

export function DependencyMap({ graph, impact, onNodeSelect, onBackgroundSelect, teamServices }: DependencyMapProps) {
  const containerRef = useRef<HTMLDivElement>(null);
  const cyRef = useRef<Core | null>(null);
  const onSelectRef = useRef(onNodeSelect);
  onSelectRef.current = onNodeSelect;
  const onBackgroundRef = useRef(onBackgroundSelect);
  onBackgroundRef.current = onBackgroundSelect;
  const scheme = useComputedColorScheme('light');

  // Harita bir kez kurulur. Yeni toplama turunda yalnızca eleman verisi güncellenir (aşağıda);
  // böylece seçim, yakınlaştırma ve kullanıcının taşıdığı düğüm konumları korunur.
  useEffect(() => {
    const cy = cytoscape({
      container: containerRef.current,
      style: buildMapStyles(scheme),
      minZoom: 0.3,
      maxZoom: 2.5,
      wheelSensitivity: 0.3,
    });
    cy.on('tap', 'node', (evt) => onSelectRef.current?.(evt.target.id()));
    cy.on('tap', (evt) => {
      if (evt.target === cy) onBackgroundRef.current?.();
    });
    cyRef.current = cy;

    // Kapsayıcının boyutu ilk ölçümde, yan panel açılıp kapanınca ve pencere değişince değişir;
    // tuval yeniden boyutlanır ve görünüm sığdırılır (düğüm konumları değişmez).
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
    // Tema yalnızca stili günceller (aşağıda); örnek bileşen ömrü boyunca tek kalır.
  }, []);

  useEffect(() => {
    cyRef.current?.style(buildMapStyles(scheme));
  }, [scheme]);

  // Bu efekt etki efektinden önce gelmelidir: sınıfları yeniden yazar, etki sınıfları sonra eklenir.
  useEffect(() => {
    const cy = cyRef.current;
    if (!cy) return;
    if (syncElements(cy, graph)) {
      cy.layout(LAYOUT).run();
    }
  }, [graph]);

  useEffect(() => {
    if (cyRef.current) applyImpact(cyRef.current, graph, impact);
  }, [graph, impact]);

  useEffect(() => {
    if (cyRef.current) applyTeam(cyRef.current, impact ? null : teamServices);
  }, [graph, impact, teamServices]);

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
