// Mock mod, sözleşmenin örnek yanıtlarını doğrudan docs/api-examples/ klasöründen okur:
// örnekler tek yerde durur, mock ve sözleşme testleri aynı dosyayı kullanır.
import graphExample from '../../../docs/api-examples/graph.json';
import impactExample from '../../../docs/api-examples/impact.json';
import criticalityExample from '../../../docs/api-examples/criticality.json';
import ingestStatusExample from '../../../docs/api-examples/ingest-status.json';
import type { ApiClient } from './client';
import { ApiRequestError } from './errors';
import type {
  CriticalityResponse,
  GraphResponse,
  ImpactResponse,
  IngestStatus,
} from './types';

// JSON importunda metin birlikleri (örn. 'KESIN') string'e genişler; bu yüzden tip ataması
// yapılır ve örneklerin sözleşmeye uyumu ayrıca examples.test.ts ile çalışma anında doğrulanır.
export const examples = {
  graph: graphExample as GraphResponse,
  impact: impactExample as ImpactResponse,
  criticality: criticalityExample as CriticalityResponse,
  ingestStatus: ingestStatusExample as IngestStatus,
};
const { graph, impact, criticality, ingestStatus } = examples;

function respond<T>(data: T): Promise<T> {
  // Yükleniyor durumunun arayüzde görünmesi için küçük bir gecikme.
  return new Promise((resolve) => setTimeout(() => resolve(structuredClone(data)), 150));
}

export function createMockClient(): ApiClient {
  return {
    getGraph: () => respond(graph),
    getImpact: ({ service }) => {
      if (service !== impact.service) {
        return Promise.reject(
          new ApiRequestError({
            status: 404,
            code: 'SERVICE_NOT_FOUND',
            message: `Mock modda örnek yok: ${service}`,
            hint: `Mock modda yalnızca ${impact.service} için etki örneği var`,
          }),
        );
      }
      return respond(impact);
    },
    getCriticality: () => respond(criticality),
    getIngestStatus: () => respond(ingestStatus),
  };
}
