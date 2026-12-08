// jsdom'da canvas yok; testlerde Cytoscape headless çalışır ve oluşturulan örnekler
// olay tetiklemek için burada tutulur.
import type { Core } from 'cytoscape';

export const cyInstances: Core[] = [];

export function lastCy(): Core {
  const cy = cyInstances[cyInstances.length - 1];
  if (!cy) throw new Error('Cytoscape örneği oluşturulmadı');
  return cy;
}
