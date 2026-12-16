import { examples } from '../api/mock';
import type { AnalysisConfig, ImpactResponse } from '../api/types';

/**
 * notification değişince beklenen etki (Test Ortamı Tasarımı bölüm 4): tüm etki potansiyeldir,
 * çünkü zincir yalnızca STATIC kaynaklı #9 (transfer -> notification) kenarından geçer.
 * Risk değerleri bu testlerde anlam taşımaz; örnek dosyada notification için gerçek yanıt yok.
 */
export const notificationImpact: ImpactResponse = {
  ...structuredClone(examples.impact),
  service: 'notification',
  summary: {
    ...examples.impact.summary,
    riskLevel: 'DUSUK',
    certainCount: 0,
    potentialCount: 3,
    impactedTeams: 3,
    spofCandidate: false,
  },
  impacted: [
    { service: 'transfer', distance: 1, strength: 3, class: 'POTANSIYEL', path: ['transfer', 'notification'],
      team: 'Ödemeler Ekibi', domain: 'Ödemeler', contact: '#odemeler-ekibi', tier: 1 },
    { service: 'channel-api', distance: 2, strength: 3, class: 'POTANSIYEL',
      path: ['channel-api', 'transfer', 'notification'],
      team: 'Kanallar Ekibi', domain: 'Kanallar', contact: '#kanallar-ekibi', tier: 1 },
    { service: 'ledger', distance: 2, strength: 3, class: 'POTANSIYEL', path: ['ledger', 'transfer', 'notification'],
      team: 'Hesap Ekibi', domain: 'Hesaplar', contact: '#hesap-ekibi', tier: 2 },
  ],
  teams: [
    { team: 'Ödemeler Ekibi', contact: '#odemeler-ekibi', services: ['transfer'] },
    { team: 'Kanallar Ekibi', contact: '#kanallar-ekibi', services: ['channel-api'] },
    { team: 'Hesap Ekibi', contact: '#hesap-ekibi', services: ['ledger'] },
  ],
};

export const BALANCE_ENDPOINT = 'GET /accounts/{id}/balance';

/**
 * account GET /accounts/{id}/balance değişince beklenen endpoint seviyesi etki (D4 tablosu): yalnızca bu ucu
 * çağıran channel-api ve transfer doğrudan, onlara bağımlı ledger ve notification dolaylı etkilenir.
 * customer başka bir ucu (GET /accounts/summary) çağırdığı için, onun üzerinden gelen fraud da listede yoktur.
 */
export const balanceEndpointImpact: ImpactResponse = (() => {
  const base = structuredClone(examples.impact);
  const excluded = new Set(['customer', 'fraud']);
  const impacted = base.impacted.filter((i) => !excluded.has(i.service));
  const teams = base.teams.filter((t) => t.services.every((s) => !excluded.has(s)));
  return {
    ...base,
    endpoint: BALANCE_ENDPOINT,
    granularity: 'ENDPOINT',
    summary: { ...base.summary, certainCount: impacted.length, impactedTeams: teams.length },
    impacted,
    teams,
  };
})();

export function configWithMaxDepth(maxDepth: number): AnalysisConfig {
  const config = structuredClone(examples.config);
  config.analysis.maxDepth = maxDepth;
  return config;
}
