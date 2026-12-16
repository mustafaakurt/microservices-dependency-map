import type { CriticalityRow, RiskLevel } from '../../api/types';

const ORDER: Record<RiskLevel, number> = { YUKSEK: 3, ORTA: 2, DUSUK: 1 };

/**
 * Ekibin en yüksek risk seviyesi: servislerinin /criticality satırlarındaki riskLevel'ların en yükseği.
 * Kritiklik listesinde bulunmayan servis yok sayılır; hiçbirinin bilgisi yoksa null döner (bilinmiyor).
 */
export function teamMaxRiskLevel(
  services: readonly string[],
  rows: readonly Pick<CriticalityRow, 'service' | 'riskLevel'>[] | undefined,
): RiskLevel | null {
  if (!rows) return null;
  const members = new Set(services);
  let max: RiskLevel | null = null;
  for (const row of rows) {
    if (members.has(row.service) && (max === null || ORDER[row.riskLevel] > ORDER[max])) max = row.riskLevel;
  }
  return max;
}
