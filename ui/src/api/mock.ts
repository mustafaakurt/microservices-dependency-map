// Mock mod, sözleşmenin örnek yanıtlarını doğrudan docs/api-examples/ klasöründen okur:
// örnekler tek yerde durur, mock ve sözleşme testleri aynı dosyayı kullanır.
import graphExample from '../../../docs/api-examples/graph.json';
import impactExample from '../../../docs/api-examples/impact.json';
import serviceDetailExample from '../../../docs/api-examples/service-detail.json';
import criticalityExample from '../../../docs/api-examples/criticality.json';
import ingestStatusExample from '../../../docs/api-examples/ingest-status.json';
import ingestStatusInitialExample from '../../../docs/api-examples/ingest-status-initial.json';
import cyclesExample from '../../../docs/api-examples/cycles.json';
import teamsExample from '../../../docs/api-examples/teams.json';
import configExample from '../../../docs/api-examples/config.json';
import type { ApiClient } from './client';
import { ApiRequestError } from './errors';
import type {
  AnalysisConfig,
  CriticalityResponse,
  CyclesResponse,
  GraphResponse,
  ImpactResponse,
  IngestStatus,
  ServiceDetail,
  TeamsResponse,
} from './types';

// JSON importunda metin birlikleri (örn. 'KESIN') string'e genişler; bu yüzden tip ataması
// yapılır ve örneklerin sözleşmeye uyumu ayrıca examples.test.ts ile çalışma anında doğrulanır.
export const examples = {
  graph: graphExample as GraphResponse,
  impact: impactExample as ImpactResponse,
  serviceDetail: serviceDetailExample as ServiceDetail,
  criticality: criticalityExample as CriticalityResponse,
  ingestStatus: ingestStatusExample as IngestStatus,
  ingestStatusInitial: ingestStatusInitialExample as IngestStatus,
  cycles: cyclesExample as CyclesResponse,
  teams: teamsExample as TeamsResponse,
  config: configExample as AnalysisConfig,
};
const { graph, impact, serviceDetail, criticality, cycles, teams, ingestStatus, config } = examples;

function respond<T>(data: T): Promise<T> {
  // Yükleniyor durumunun arayüzde görünmesi için küçük bir gecikme.
  return new Promise((resolve) => setTimeout(() => resolve(structuredClone(data)), 150));
}

/** Örnek dosyalarda yalnızca bir servisin etkisi ve detayı var; diğerleri için sözleşmedeki 404 döner. */
function noExample(service: string, what: string): Promise<never> {
  return Promise.reject(
    new ApiRequestError({
      status: 404,
      code: 'SERVICE_NOT_FOUND',
      message: `Mock modda örnek yok: ${service}`,
      hint: `Mock modda yalnızca ${impact.service} için ${what} örneği var`,
    }),
  );
}

export function createMockClient(): ApiClient {
  return {
    mode: 'mock',
    getGraph: () => respond(graph),
    getImpact: ({ service }) => (service === impact.service ? respond(impact) : noExample(service, 'etki')),
    getServiceDetail: (name) =>
      name === serviceDetail.name ? respond(serviceDetail) : noExample(name, 'servis detayı'),
    getConfig: () => respond(config),
    getCriticality: () => respond(criticality),
    getCycles: () => respond(cycles),
    getTeams: () => respond(teams),
    getIngestStatus: () => respond(ingestStatus),
    refreshIngest: () => respond(undefined),
  };
}
