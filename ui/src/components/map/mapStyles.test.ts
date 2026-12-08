import { describe, expect, it } from 'vitest';
import { asyncEdgeColor, mapNeutralColors, riskLevelColor, semanticColor } from '../../theme/semantics';
import { buildMapStyles } from './mapStyles';

type Rule = { selector: string; style: Record<string, unknown> };

const rulesFor = (scheme: 'light' | 'dark') => buildMapStyles(scheme) as Rule[];
const rule = (rules: Rule[], selector: string) => {
  const r = rules.find((x) => x.selector === selector);
  if (!r) throw new Error(`seçici yok: ${selector}`);
  return r.style;
};

describe.each(['light', 'dark'] as const)('buildMapStyles (%s)', (scheme) => {
  const rules = rulesFor(scheme);

  it('çizgi stili yalnızca kesinliğe bağlı: KESIN düz, POTANSIYEL kesikli', () => {
    expect(rule(rules, 'edge[dependencyClass = "KESIN"]')['line-style']).toBe('solid');
    expect(rule(rules, 'edge[dependencyClass = "POTANSIYEL"]')['line-style']).toBe('dashed');
    const withLineStyle = rules.filter((r) => 'line-style' in r.style).map((r) => r.selector);
    expect(withLineStyle.sort()).toEqual(['edge[dependencyClass = "KESIN"]', 'edge[dependencyClass = "POTANSIYEL"]']);
  });

  it('asenkron kenar ayrı renk ve via etiketiyle ayrışır, çizgi stili koymaz', () => {
    const s = rule(rules, 'edge.async');
    expect(s['line-color']).toBe(asyncEdgeColor(scheme));
    expect(s['target-arrow-color']).toBe(asyncEdgeColor(scheme));
    expect(s.label).toBe('data(viaLabel)');
    expect(s).not.toHaveProperty('line-style');
  });

  it('kalınlık güvene göre, ok uçları üçgen', () => {
    const s = rule(rules, 'edge');
    expect(s.width).toBe('mapData(confidence, 1, 10, 1, 6)');
    expect(s['target-arrow-shape']).toBe('triangle');
  });

  it('boyut tier gösterir: tier 1 en büyük', () => {
    const size = (sel: string) => Number(rule(rules, sel).width);
    expect(size('node[tier = 1]')).toBeGreaterThan(size('node[tier = 2]'));
    expect(size('node[tier = 2]')).toBeGreaterThan(size('node[tier >= 3]'));
    for (const sel of ['node[tier = 1]', 'node[tier = 2]', 'node[tier >= 3]']) {
      expect(rule(rules, sel)).not.toHaveProperty('border-color');
    }
  });

  it.each(['YUKSEK', 'ORTA', 'DUSUK'] as const)('riskLevel %s dolgu rengi sözlükten gelir', (level) => {
    expect(rule(rules, `node[riskLevel = "${level}"]`)['background-color']).toBe(riskLevelColor(level, scheme));
  });

  it('döngü üyesi kalın ve belirgin kenarlıkla çizilir', () => {
    const s = rule(rules, 'node.cycle');
    expect(Number(s['border-width'])).toBeGreaterThanOrEqual(4);
    expect(s['border-color']).toBe(semanticColor('cycle', scheme));
  });

  it('dış sistem altıgen çizilir', () => {
    expect(rule(rules, 'node.external').shape).toBe('hexagon');
  });

  it('stillerde sözlük dışı renk kodu yok', () => {
    const json = JSON.stringify(rules);
    const allowed = new Set<string>([
      asyncEdgeColor(scheme), semanticColor('cycle', scheme),
      ...(['YUKSEK', 'ORTA', 'DUSUK'] as const).map((l) => riskLevelColor(l, scheme)),
    ]);
    Object.values(mapNeutralColors).forEach((c) => allowed.add(c[scheme]));
    for (const hex of json.match(/#[0-9a-f]{6}/gi) ?? []) expect(allowed).toContain(hex);
  });
});
