import { describe, expect, it } from 'vitest';
import { examples } from '../../api/mock';
import type { CriticalityRow } from '../../api/types';
import { teamMaxRiskLevel } from './teamRisk';

const rows: Pick<CriticalityRow, 'service' | 'riskLevel'>[] = [
  { service: 'a', riskLevel: 'DUSUK' },
  { service: 'b', riskLevel: 'YUKSEK' },
  { service: 'c', riskLevel: 'ORTA' },
];

describe('teamMaxRiskLevel', () => {
  it('ekibin servisleri arasındaki en yüksek risk seviyesini döner', () => {
    expect(teamMaxRiskLevel(['a', 'c'], rows)).toBe('ORTA');
    expect(teamMaxRiskLevel(['a', 'b', 'c'], rows)).toBe('YUKSEK');
    expect(teamMaxRiskLevel(['a'], rows)).toBe('DUSUK');
  });

  it('kritiklik listesinde olmayan servis yok sayılır', () => {
    expect(teamMaxRiskLevel(['a', 'bilinmeyen'], rows)).toBe('DUSUK');
  });

  it('hiçbir servisin risk bilgisi yoksa null döner', () => {
    expect(teamMaxRiskLevel(['bilinmeyen'], rows)).toBeNull();
    expect(teamMaxRiskLevel([], rows)).toBeNull();
    expect(teamMaxRiskLevel(['a'], undefined)).toBeNull();
  });

  it('örnek veride Hesap Ekibi (account YUKSEK, core-banking ORTA, ledger DUSUK) yüksek risktedir', () => {
    const team = examples.teams.find((t) => t.team === 'Hesap Ekibi')!;
    expect(teamMaxRiskLevel(team.services, examples.criticality)).toBe('YUKSEK');
  });
});
