import { Badge, type BadgeProps, useComputedColorScheme } from '@mantine/core';
import type { RiskLevel } from '../api/types';
import { riskLevelBadges, riskLevelColor, riskLevelTextColor } from '../theme/semantics';

interface RiskLevelBadgeProps {
  level: RiskLevel;
  size?: BadgeProps['size'];
}

/** Risk seviyesi rozeti; dolgusu haritanın risk modundaki düğüm rengiyle aynıdır, metin rengi tek başına anlam taşımaz. */
export function RiskLevelBadge({ level, size = 'md' }: RiskLevelBadgeProps) {
  const scheme = useComputedColorScheme('light');
  return (
    <Badge
      variant="filled"
      size={size}
      style={{ backgroundColor: riskLevelColor(level, scheme), color: riskLevelTextColor(scheme) }}
    >
      {riskLevelBadges[level].text}
    </Badge>
  );
}
