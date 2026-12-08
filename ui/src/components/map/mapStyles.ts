import type { StylesheetJson } from 'cytoscape';
import type { RiskLevel } from '../../api/types';
import {
  asyncEdgeColor,
  mapNeutralColors,
  riskLevelColor,
  semanticColor,
  type ColorScheme,
} from '../../theme/semantics';

// Her görsel boyut tek anlam taşır:
//   düğüm boyutu = tier, dolgu = risk seviyesi, kalın kenarlık = döngü üyesi, altıgen = dış sistem;
//   kenar çizgi stili = kesinlik, kalınlık = güven, renk ve etiket = asenkron (Kafka).
const TIER_SIZE = { 1: 64, 2: 50, 3: 38 } as const;
const RISK_LEVELS: RiskLevel[] = ['YUKSEK', 'ORTA', 'DUSUK'];

export function buildMapStyles(scheme: ColorScheme): StylesheetJson {
  const n = (key: keyof typeof mapNeutralColors) => mapNeutralColors[key][scheme];

  return [
    {
      selector: 'node',
      style: {
        label: 'data(label)',
        'text-valign': 'bottom',
        'text-margin-y': 6,
        'font-size': 12,
        color: n('label'),
        'text-background-color': n('labelBackground'),
        'text-background-opacity': 0.8,
        'text-background-padding': '2px',
        shape: 'round-rectangle',
        'border-width': 1,
        'border-color': n('nodeBorder'),
      },
    },
    { selector: 'node[tier = 1]', style: { width: TIER_SIZE[1], height: TIER_SIZE[1] } },
    { selector: 'node[tier = 2]', style: { width: TIER_SIZE[2], height: TIER_SIZE[2] } },
    { selector: 'node[tier >= 3]', style: { width: TIER_SIZE[3], height: TIER_SIZE[3] } },
    ...RISK_LEVELS.map((level) => ({
      selector: `node[riskLevel = "${level}"]`,
      style: { 'background-color': riskLevelColor(level, scheme) },
    })),
    { selector: 'node.external', style: { shape: 'hexagon' } },
    { selector: 'node.cycle', style: { 'border-width': 5, 'border-color': semanticColor('cycle', scheme) } },
    {
      selector: 'edge',
      style: {
        width: 'mapData(confidence, 1, 10, 1, 6)',
        'curve-style': 'bezier',
        'line-color': n('edge'),
        'target-arrow-shape': 'triangle',
        'target-arrow-color': n('edge'),
        'arrow-scale': 1.1,
      },
    },
    { selector: 'edge[dependencyClass = "KESIN"]', style: { 'line-style': 'solid' } },
    {
      selector: 'edge[dependencyClass = "POTANSIYEL"]',
      style: { 'line-style': 'dashed', 'line-dash-pattern': [8, 5] },
    },
    {
      selector: 'edge.async',
      style: {
        'line-color': asyncEdgeColor(scheme),
        'target-arrow-color': asyncEdgeColor(scheme),
        label: 'data(viaLabel)',
        'font-size': 10,
        color: asyncEdgeColor(scheme),
        'text-rotation': 'autorotate',
        'text-background-color': n('labelBackground'),
        'text-background-opacity': 0.85,
        'text-background-padding': '2px',
      },
    },
  ];
}
