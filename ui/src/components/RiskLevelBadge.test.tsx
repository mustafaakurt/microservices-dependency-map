import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { renderWithProviders } from '../test/render';
import { riskLevelColor, riskLevelTextColor } from '../theme/semantics';
import { RiskLevelBadge } from './RiskLevelBadge';

describe('RiskLevelBadge', () => {
  it.each([
    ['YUKSEK', 'Yüksek risk'],
    ['ORTA', 'Orta risk'],
    ['DUSUK', 'Düşük risk'],
  ] as const)('%s rozeti haritanın risk modundaki dolgu rengini kullanır', (level, text) => {
    renderWithProviders(<RiskLevelBadge level={level} />);

    const badge = screen.getByText(text).closest('.mantine-Badge-root') as HTMLElement;
    // Testlerde tema açıktır (matchMedia false döner).
    expect(badge).toHaveStyle({
      backgroundColor: riskLevelColor(level, 'light'),
      color: riskLevelTextColor('light'),
    });
  });
});
