import type { RiskLevel } from '../api/types';
// Anlam sözlüğü: arayüzdeki her anlamın tek tanımı. Bileşenler renk kodu yazmaz, buradan okur.
// Renk tek başına anlam taşımaz: her anlamın bir çizgi stili ve metinli rozeti de vardır.

export type ColorScheme = 'light' | 'dark';

export type SemanticKey = 'direct' | 'indirect' | 'potential' | 'changed' | 'cycle' | 'spof';

export type LineStyle = 'solid' | 'dashed' | 'dotted';

export interface SemanticDefinition {
  /** Kullanıcıya görünen ad. */
  label: string;
  /** Kısa açıklama (lejant ve aria-label için). */
  description: string;
  /** Harita ve vurgu rengi; her iki temada okunur kalacak şekilde ayrı seçilir. */
  color: Record<ColorScheme, string>;
  /** Kenar veya düğüm çerçevesi stili: kesin etki düz, potansiyel etki kesikli. */
  lineStyle: LineStyle;
  /** Renkten bağımsız ayırt etmek için rozet metni. */
  badge: {
    text: string;
    /** Mantine renk adı; rozet temaya göre kendi tonunu seçer. */
    mantineColor: string;
  };
}

export const semantics: Record<SemanticKey, SemanticDefinition> = {
  changed: {
    label: 'Değişen servis',
    description: 'Etki analizi bu servis için yapılıyor',
    color: { light: '#5f3dc4', dark: '#b197fc' },
    lineStyle: 'solid',
    badge: { text: 'Değişen', mantineColor: 'violet' },
  },
  direct: {
    label: 'Doğrudan etki',
    description: 'Değişen servise doğrudan bağımlı (mesafe 1), kesin',
    color: { light: '#c92a2a', dark: '#ff8787' },
    lineStyle: 'solid',
    badge: { text: 'Doğrudan', mantineColor: 'red' },
  },
  indirect: {
    label: 'Dolaylı etki',
    description: 'Değişen servise zincirle bağımlı (mesafe 2 ve üzeri), kesin',
    color: { light: '#d9480f', dark: '#ffa94d' },
    lineStyle: 'solid',
    badge: { text: 'Dolaylı', mantineColor: 'orange' },
  },
  potential: {
    label: 'Potansiyel etki',
    description: 'Zincirde güveni düşük (7 altı) bir kenar var',
    color: { light: '#946800', dark: '#ffd43b' },
    lineStyle: 'dashed',
    badge: { text: 'Potansiyel', mantineColor: 'yellow' },
  },
  cycle: {
    label: 'Döngü üyesi',
    description: 'Döngüsel bağımlılığın parçası',
    color: { light: '#0b7285', dark: '#66d9e8' },
    lineStyle: 'dotted',
    badge: { text: 'Döngü', mantineColor: 'cyan' },
  },
  spof: {
    label: 'SPOF adayı',
    description: 'Kesin etki alanı servislerin en az %70’i: tek hata noktası adayı',
    color: { light: '#a61e4d', dark: '#f783ac' },
    lineStyle: 'solid',
    badge: { text: 'SPOF adayı', mantineColor: 'pink' },
  },
};

export const semanticKeys = Object.keys(semantics) as SemanticKey[];

export function semanticColor(key: SemanticKey, scheme: ColorScheme): string {
  return semantics[key].color[scheme];
}

// Harita renkleri. Etki anlamlarından (yukarıdaki sözlük) ayrı tutulur: seçim yokken düğüm dolgusu
// risk seviyesidir; bir servis seçilince dolgu yukarıdaki etki anlamlarına geçer (iki mod).

/** Düğüm dolgusu: risk seviyesi. Etiket düğümün altında durduğu için dolgu metin taşımaz. */
export const riskLevelColors: Record<RiskLevel, Record<ColorScheme, string>> = {
  YUKSEK: { light: '#ff8787', dark: '#e03131' },
  ORTA: { light: '#ffc078', dark: '#e8590c' },
  DUSUK: { light: '#8ce99a', dark: '#2f9e44' },
};

export function riskLevelColor(level: RiskLevel, scheme: ColorScheme): string {
  return riskLevelColors[level][scheme];
}

/**
 * Risk seviyesi rozetinin metin rengi. Rozet dolgusu haritadaki düğüm dolgusuyla aynıdır (riskLevelColors);
 * metin her iki temada bu dolguların üzerinde WCAG AA (4,5) karşıtlığını sağlar.
 */
export const riskLevelText: Record<ColorScheme, string> = { light: '#212529', dark: '#000000' };

export function riskLevelTextColor(scheme: ColorScheme): string {
  return riskLevelText[scheme];
}

/** Risk seviyesi API'de kod olarak gelir (YUKSEK...); arayüzde bu metinle, harita rengiyle gösterilir. */
export const riskLevelBadges: Record<RiskLevel, { text: string }> = {
  YUKSEK: { text: 'Yüksek risk' },
  ORTA: { text: 'Orta risk' },
  DUSUK: { text: 'Düşük risk' },
};

/** Asenkron (Kafka, CONSUMES) kenar rengi; çizgi stili kesinliğe ayrılmıştır. */
export const asyncEdge: Record<ColorScheme, string> = { light: '#3b5bdb', dark: '#91a7ff' };

export function asyncEdgeColor(scheme: ColorScheme): string {
  return asyncEdge[scheme];
}

/** Haritanın nötr renkleri: varsayılan kenar, etiket metni, düğüm çerçevesi, etkilenmeyen düğüm dolgusu. */
export const mapNeutralColors = {
  edge: { light: '#868e96', dark: '#909296' },
  label: { light: '#212529', dark: '#e9ecef' },
  labelBackground: { light: '#ffffff', dark: '#1a1b1e' },
  nodeBorder: { light: '#495057', dark: '#c1c2c5' },
  unaffected: { light: '#ced4da', dark: '#5c5f66' },
} satisfies Record<string, Record<ColorScheme, string>>;
