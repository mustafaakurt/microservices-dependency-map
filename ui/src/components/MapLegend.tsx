import { Group, Text, useComputedColorScheme } from '@mantine/core';
import type { ReactNode } from 'react';
import type { RiskLevel } from '../api/types';
import { spofBadge } from './map/mapStyles';
import {
  asyncEdgeColor,
  mapNeutralColors,
  riskLevelBadges,
  riskLevelColor,
  semanticColor,
  semantics,
  type ColorScheme,
  type SemanticKey,
} from '../theme/semantics';

export type MapMode = 'risk' | 'impact' | 'team';

// Lejant yalnızca haritanın o moddaki görsel anlamlarını listeler; haritada karşılığı olmayan öğe yoktur.
// Örnek şekiller haritadaki çizimle aynı renk ve çizgi stilini kullanır.

const SIZE = 14;

function NodeSample({ fill, border, borderWidth = 1, dashed = false, opacity = 1, hexagon = false }: {
  fill: string; border: string; borderWidth?: number; dashed?: boolean; opacity?: number; hexagon?: boolean;
}) {
  const common = { fill, stroke: border, strokeWidth: borderWidth, strokeDasharray: dashed ? '3 2' : undefined, opacity };
  return (
    <svg width={SIZE} height={SIZE} viewBox="0 0 14 14" aria-hidden focusable="false">
      {hexagon ? (
        <polygon points="3.5,1.5 10.5,1.5 13,7 10.5,12.5 3.5,12.5 1,7" {...common} />
      ) : (
        <rect x="1.5" y="1.5" width="11" height="11" rx="3" {...common} />
      )}
    </svg>
  );
}

function EdgeSample({ color, dashed = false }: { color: string; dashed?: boolean }) {
  return (
    <svg width={24} height={SIZE} viewBox="0 0 24 14" aria-hidden focusable="false">
      <line x1="1" y1="7" x2="18" y2="7" stroke={color} strokeWidth="2" strokeDasharray={dashed ? '4 3' : undefined} />
      <polygon points="18,3 23,7 18,11" fill={color} />
    </svg>
  );
}

interface LegendItem {
  label: string;
  description: string;
  sample: ReactNode;
}

function riskItems(scheme: ColorScheme): LegendItem[] {
  const n = (key: keyof typeof mapNeutralColors) => mapNeutralColors[key][scheme];
  const levels: RiskLevel[] = ['YUKSEK', 'ORTA', 'DUSUK'];
  return [
    ...levels.map((level) => ({
      label: riskLevelBadges[level].text,
      description: 'Düğüm dolgusu: servisin risk seviyesi',
      sample: <NodeSample fill={riskLevelColor(level, scheme)} border={n('nodeBorder')} />,
    })),
    {
      label: 'Kesin bağımlılık',
      description: 'Düz kenar: güven 7 ve üzeri; kalınlık güveni gösterir',
      sample: <EdgeSample color={n('edge')} />,
    },
    {
      label: 'Potansiyel bağımlılık',
      description: 'Kesikli kenar: güven 7 altı',
      sample: <EdgeSample color={n('edge')} dashed />,
    },
    {
      label: 'Asenkron (Kafka)',
      description: 'Mavi kenar ve topic etiketi: tüketici, üreticiye bağımlıdır',
      sample: <EdgeSample color={asyncEdgeColor(scheme)} />,
    },
    {
      label: semantics.cycle.label,
      description: `Kalın kenarlık: ${semantics.cycle.description}`,
      sample: <NodeSample fill={n('labelBackground')} border={semanticColor('cycle', scheme)} borderWidth={3} />,
    },
    {
      label: 'Dış sistem',
      description: 'Altıgen: platformun izlemediği dış sistem',
      sample: <NodeSample fill={n('labelBackground')} border={n('nodeBorder')} hexagon />,
    },
    {
      label: semantics.spof.label,
      description: `Köşedeki ünlem rozeti: ${semantics.spof.description}`,
      sample: <img src={spofBadge(semanticColor('spof', scheme), n('labelBackground'))} width={SIZE} height={SIZE} alt="" />,
    },
  ];
}

function impactItems(scheme: ColorScheme): LegendItem[] {
  const n = (key: keyof typeof mapNeutralColors) => mapNeutralColors[key][scheme];
  const keyed = (key: SemanticKey, border: string, borderWidth: number, dashed = false): LegendItem => ({
    label: semantics[key].label,
    description: semantics[key].description,
    sample: (
      <NodeSample fill={semanticColor(key, scheme)} border={border} borderWidth={borderWidth} dashed={dashed} />
    ),
  });
  return [
    keyed('changed', n('nodeBorder'), 3),
    keyed('direct', semanticColor('direct', scheme), 1),
    keyed('indirect', semanticColor('indirect', scheme), 1),
    keyed('potential', n('nodeBorder'), 1.5, true),
    {
      label: 'Etkilenmeyen',
      description: 'Soluk: seçili servisteki değişiklikten etkilenmez',
      sample: <NodeSample fill={n('unaffected')} border={n('unaffected')} opacity={0.4} />,
    },
  ];
}

/** Ekip modunda düğümler risk dolgusunu korur; lejant hangi ekibin vurgulandığını ve soluk düğümleri ekler. */
function teamItems(scheme: ColorScheme, team: string): LegendItem[] {
  const n = (key: keyof typeof mapNeutralColors) => mapNeutralColors[key][scheme];
  return [
    {
      label: `Ekip: ${team}`,
      description: 'Vurgulu düğümler bu ekibin servisleridir; tekrar tıklama veya Esc vurguyu kaldırır',
      sample: <NodeSample fill={n('labelBackground')} border={n('nodeBorder')} borderWidth={2} />,
    },
    ...riskItems(scheme),
    {
      label: 'Ekip dışı',
      description: 'Soluk: vurgulanan ekibe ait olmayan servis ve bağımlılık',
      sample: <NodeSample fill={n('unaffected')} border={n('unaffected')} opacity={0.4} />,
    },
  ];
}

const MODE_LABELS: Record<MapMode, string> = { risk: 'risk modu', impact: 'etki modu', team: 'ekip modu' };

export function MapLegend({ mode, team }: { mode: MapMode; team?: string }) {
  const scheme = useComputedColorScheme('light');
  const items =
    mode === 'impact' ? impactItems(scheme) : mode === 'team' ? teamItems(scheme, team ?? '') : riskItems(scheme);
  return (
    <Group
      component="ul"
      aria-label={`Harita lejantı: ${MODE_LABELS[mode]}`}
      gap="sm"
      m={0}
      p={0}
      style={{ listStyle: 'none' }}
    >
      {items.map((item) => (
        <Group component="li" key={item.label} gap={4} wrap="nowrap" title={item.description}>
          {item.sample}
          <Text size="xs" fw={mode === 'team' && item === items[0] ? 700 : undefined}>
            {item.label}
          </Text>
        </Group>
      ))}
    </Group>
  );
}
