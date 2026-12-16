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

  it('potansiyel kenar diğer kenarların üstünde çizilir (aynı doğrudaki kenarların altında kalmaz)', () => {
    const base = Number(rule(rules, 'edge')['z-index'] ?? 0);
    expect(Number(rule(rules, 'edge[dependencyClass = "POTANSIYEL"]')['z-index'])).toBeGreaterThan(base);
  });

  it('asenkron kenar kavisli çizilir ve topic etiketi çizgiden kaydırılır', () => {
    const s = rule(rules, 'edge.async');
    expect(s['curve-style']).toBe('unbundled-bezier');
    expect(Number(s['control-point-distances'])).not.toBe(0);
    expect(Number(s['text-margin-y'])).not.toBe(0);
  });

  it('SPOF adayı düğüm köşesinde rozetle işaretlenir; rozet kutudan taşmaz', () => {
    const s = rule(rules, 'node[?spofCandidate]');
    expect(String(s['background-image'])).toMatch(/^data:image\/svg\+xml,/);
    expect(decodeURIComponent(String(s['background-image']))).toContain(semanticColor('spof', scheme));
    expect(s['background-position-x']).toBe('100%');
    expect(s['background-position-y']).toBe('0%');
    expect(s['background-clip']).toBe('none');
    expect(s['bounds-expansion']).toBeDefined();
  });

  it('etki modunda SPOF rozeti gizlenir (lejant etki modunda yalnızca etki sınıflarını anlatır)', () => {
    for (const sel of ['node.impact-changed', 'node.impact-direct', 'node.impact-indirect', 'node.impact-potential',
      'node.impact-none']) {
      expect(rule(rules, sel)['background-image']).toBe('none');
    }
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

  describe('etki modu (servis seçiliyken)', () => {
    const index = (sel: string) => rules.findIndex((r) => r.selector === sel);

    it.each([
      ['node.impact-changed', 'changed'],
      ['node.impact-direct', 'direct'],
      ['node.impact-indirect', 'indirect'],
      ['node.impact-potential', 'potential'],
    ] as const)('%s dolgusu sözlükteki %s rengidir', (selector, key) => {
      expect(rule(rules, selector)['background-color']).toBe(semanticColor(key, scheme));
    });

    it('etki dolgusu risk dolgusunu ezer (kural sırası risk kurallarından sonra)', () => {
      const lastRisk = Math.max(...(['YUKSEK', 'ORTA', 'DUSUK'] as const).map((l) => index(`node[riskLevel = "${l}"]`)));
      for (const sel of ['node.impact-changed', 'node.impact-direct', 'node.impact-indirect',
        'node.impact-potential', 'node.impact-none']) {
        expect(index(sel)).toBeGreaterThan(lastRisk);
      }
    });

    it('potansiyel etki renge ek olarak kesikli kenarlıkla ayrılır; kesin etki düz', () => {
      expect(rule(rules, 'node.impact-potential')['border-style']).toBe('dashed');
      expect(rule(rules, 'node.impact-direct')['border-style']).toBe('solid');
      expect(rule(rules, 'node.impact-indirect')['border-style']).toBe('solid');
    });

    it('değişen servis kalın kenarlıkla da ayrılır', () => {
      expect(Number(rule(rules, 'node.impact-changed')['border-width'])).toBeGreaterThanOrEqual(4);
    });

    it('etkilenmeyen düğüm ve kenarlar soluklaşır, risk dolgusu nötre döner', () => {
      const node = rule(rules, 'node.impact-none');
      expect(Number(node.opacity)).toBeLessThan(0.5);
      expect(node['background-color']).toBe(mapNeutralColors.unaffected[scheme]);
      expect(Number(rule(rules, 'edge.impact-none').opacity)).toBeLessThan(0.5);
    });

    it('etki yolundaki kenarlar tam görünür ve öne alınır', () => {
      const s = rule(rules, 'edge.impact-path');
      expect(Number(s.opacity)).toBe(1);
      expect(Number(s['z-index'])).toBeGreaterThan(0);
    });
  });

  it('stillerde sözlük dışı renk kodu yok', () => {
    const json = JSON.stringify(rules);
    const allowed = new Set<string>([
      asyncEdgeColor(scheme), semanticColor('cycle', scheme),
      ...(['changed', 'direct', 'indirect', 'potential'] as const).map((k) => semanticColor(k, scheme)),
      ...(['YUKSEK', 'ORTA', 'DUSUK'] as const).map((l) => riskLevelColor(l, scheme)),
    ]);
    Object.values(mapNeutralColors).forEach((c) => allowed.add(c[scheme]));
    for (const hex of json.match(/#[0-9a-f]{6}/gi) ?? []) expect(allowed).toContain(hex);
  });
});
