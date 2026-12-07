import { describe, expect, it } from 'vitest';
import { semanticKeys, semantics } from './semantics';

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
