import type { StylesheetJson } from 'cytoscape';
import type { RiskLevel } from '../../api/types';
import {
  asyncEdgeColor,
  mapNeutralColors,
  riskLevelColor,
  semanticColor,
  semantics,
  type ColorScheme,
} from '../../theme/semantics';

// Her görsel boyut tek anlam taşır:
//   düğüm boyutu = tier, dolgu = risk seviyesi, kalın kenarlık = döngü üyesi, altıgen = dış sistem;
//   kenar çizgi stili = kesinlik, kalınlık = güven, renk ve etiket = asenkron (Kafka).
// Etki modunda (servis seçili) dolgu etki sınıfına geçer; risk ve etki aynı renk ailesini
// kullandığı için iki anlam aynı anda dolguda gösterilmez.
const TIER_SIZE = { 1: 64, 2: 50, 3: 38 } as const;
const RISK_LEVELS: RiskLevel[] = ['YUKSEK', 'ORTA', 'DUSUK'];
const FADED_OPACITY = 0.25;
const IMPACT_FILLS = [
  ['impact-changed', 'changed'],
  ['impact-direct', 'direct'],
  ['impact-indirect', 'indirect'],
  ['impact-potential', 'potential'],
] as const;

const SPOF_BADGE_SIZE = 20;
/** Kafka kenarının kavis genliği (px); işaret kavisin kenar yönüne göre hangi tarafa döneceğini seçer. */
const ASYNC_CURVE = 40;

/** SPOF rozeti: sözlükteki SPOF renginde daire ve ünlem; renk tek başına anlam taşımasın diye işaretli. */
export function spofBadge(fill: string, ink: string): string {
  const svg =
    `<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24">` +
    `<circle cx="12" cy="12" r="10.5" fill="${fill}" stroke="${ink}" stroke-width="2"/>` +
    `<rect x="10.6" y="5.5" width="2.8" height="8" rx="1.2" fill="${ink}"/>` +
    `<circle cx="12" cy="17.2" r="1.6" fill="${ink}"/></svg>`;
  return `data:image/svg+xml,${encodeURIComponent(svg)}`;
}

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
      // Köşe rozeti: düğümün dışına taşar ama kenar sınırı (bounds-expansion) fit hesabına dahildir.
      selector: 'node[?spofCandidate]',
      style: {
        'background-image': spofBadge(semanticColor('spof', scheme), n('labelBackground')),
        'background-width': SPOF_BADGE_SIZE,
        'background-height': SPOF_BADGE_SIZE,
        'background-fit': 'none',
        'background-position-x': '100%',
        'background-position-y': '0%',
        'background-offset-x': SPOF_BADGE_SIZE / 2,
        'background-offset-y': -SPOF_BADGE_SIZE / 2,
        'background-clip': 'none',
        'background-image-containment': 'over',
        'bounds-expansion': SPOF_BADGE_SIZE / 2,
      },
    },
    {
      selector: 'edge',
      style: {
        width: 'mapData(confidence, 1, 10, 1, 6)',
        'curve-style': 'bezier',
        'line-color': n('edge'),
        'target-arrow-shape': 'triangle',
        'target-arrow-color': n('edge'),
        'arrow-scale': 1.1,
        'z-index': 1,
      },
    },
    { selector: 'edge[dependencyClass = "KESIN"]', style: { 'line-style': 'solid' } },
    {
      // İnce ve kesikli olduğu için başka bir kenarın altında kalırsa kaybolur; üstte çizilir.
      selector: 'edge[dependencyClass = "POTANSIYEL"]',
      style: { 'line-style': 'dashed', 'line-dash-pattern': [8, 5], 'z-index': 5 },
    },
    {
      // Kafka zincirleri (ör. döngü kapatan tüketici kenarı) düz çizilince aradaki düğümün üstünden
      // geçebilir; kavis kenarı düğümlerden ve paralel kenarlardan ayırır, etiket çizgiden kaydırılır.
      selector: 'edge.async',
      style: {
        'curve-style': 'unbundled-bezier',
        'control-point-distances': ASYNC_CURVE,
        'control-point-weights': 0.5,
        'line-color': asyncEdgeColor(scheme),
        'target-arrow-color': asyncEdgeColor(scheme),
        label: 'data(viaLabel)',
        'font-size': 10,
        color: asyncEdgeColor(scheme),
        'text-rotation': 'autorotate',
        'text-margin-y': -10,
        'text-background-color': n('labelBackground'),
        'text-background-opacity': 0.85,
        'text-background-padding': '2px',
      },
    },
    // Etki modu: bu kurallar risk ve döngü kurallarından sonra gelir ki onları ezsin.
    ...IMPACT_FILLS.map(([cls, key]) => ({
      selector: `node.${cls}`,
      style: {
        'background-color': semanticColor(key, scheme),
        // Değişen servis kalın, potansiyel etki kesikli kenarlıkla renkten bağımsız da ayrılır;
        // kenarlığın görünmesi için dolgudan farklı, nötr renkle çizilir.
        'border-color': key === 'direct' || key === 'indirect' ? semanticColor(key, scheme) : n('nodeBorder'),
        'border-width': key === 'changed' ? 6 : 3,
        'border-style': semantics[key].lineStyle === 'dashed' ? 'dashed' : 'solid',
        opacity: 1,
        'background-image': 'none',
      },
    })),
    {
      selector: 'node.impact-none',
      style: {
        'background-image': 'none',
        'background-color': n('unaffected'),
        'border-color': n('unaffected'),
        'border-width': 1,
        'border-style': 'solid',
        opacity: FADED_OPACITY,
      },
    },
    { selector: 'edge.impact-path', style: { opacity: 1, 'z-index': 10 } },
    { selector: 'edge.impact-none', style: { opacity: FADED_OPACITY } },
    // Ekip vurgusu: üyeler risk dolgusunu korur (yeni renk anlamı yok), ekip dışı soluklaşır.
    { selector: 'node.team-none', style: { opacity: FADED_OPACITY } },
    { selector: 'edge.team-none', style: { opacity: FADED_OPACITY } },
  ];
}
