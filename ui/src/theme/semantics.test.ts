import { describe, expect, it } from 'vitest';
import { riskLevelColor, riskLevelTextColor, semanticKeys, semantics } from './semantics';

const HEX = /^#[0-9a-f]{6}$/i;

describe('anlam sözlüğü', () => {
  it('altı anlamın hepsini tanımlar', () => {
    expect([...semanticKeys].sort()).toEqual(
      ['changed', 'cycle', 'direct', 'indirect', 'potential', 'spof'].sort(),
    );
  });

  it.each(semanticKeys)('%s için açık ve koyu renk, rozet metni ve rozet rengi var', (key) => {
    const def = semantics[key];
    expect(def.color.light).toMatch(HEX);
    expect(def.color.dark).toMatch(HEX);
    expect(def.badge.text.trim()).not.toBe('');
    expect(def.badge.mantineColor.trim()).not.toBe('');
    expect(def.label.trim()).not.toBe('');
  });

  it('kesin ve potansiyel etki çizgi stiliyle de ayrılır', () => {
    expect(semantics.direct.lineStyle).toBe('solid');
    expect(semantics.indirect.lineStyle).toBe('solid');
    expect(semantics.potential.lineStyle).toBe('dashed');
  });

  it('rozet metinleri birbirinden farklıdır (renk tek başına anlam taşımaz)', () => {
    const texts = semanticKeys.map((k) => semantics[k].badge.text);
    expect(new Set(texts).size).toBe(texts.length);
  });
});

describe('risk seviyesi renkleri', () => {
  const luminance = (hex: string) => {
    const [r, g, b] = [1, 3, 5].map((i) => {
      const v = parseInt(hex.slice(i, i + 2), 16) / 255;
      return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
    }) as [number, number, number];
    return 0.2126 * r + 0.7152 * g + 0.0722 * b;
  };
  const contrast = (a: string, b: string) => {
    const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x) as [number, number];
    return (hi + 0.05) / (lo + 0.05);
  };

  it.each(['light', 'dark'] as const)('%s temada rozet metni harita dolgusu üzerinde okunur (WCAG AA 4,5)', (scheme) => {
    for (const level of ['YUKSEK', 'ORTA', 'DUSUK'] as const) {
      expect(contrast(riskLevelColor(level, scheme), riskLevelTextColor(scheme))).toBeGreaterThanOrEqual(4.5);
    }
  });
});
