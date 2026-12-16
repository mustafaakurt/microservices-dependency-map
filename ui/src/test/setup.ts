import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach, vi } from 'vitest';

afterEach(() => {
  cleanup();
  // Alt panelin açık/kapalı durumu oturumda tutulur; testler birbirini etkilemesin.
  window.sessionStorage.clear();
});

// jsdom'da olmayan, Mantine'in kullandığı tarayıcı API'leri.
Object.defineProperty(window, 'matchMedia', {
  writable: true,
  value: (query: string) => ({
    matches: false,
    media: query,
    onchange: null,
    addListener: () => {},
    removeListener: () => {},
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => false,
  }),
});

class ResizeObserverStub {
  observe() {}
  unobserve() {}
  disconnect() {}
}
window.ResizeObserver = ResizeObserverStub as unknown as typeof ResizeObserver;

// Cytoscape canvas ister; jsdom'da headless çalıştırılır (bkz. cytoscapeHeadless.ts).
vi.mock('cytoscape', async (importOriginal) => {
  const real = ((await importOriginal()) as { default: typeof import('cytoscape') }).default;
  const { cyInstances } = await import('./cytoscapeHeadless');
  const factory = (options: import('cytoscape').CytoscapeOptions = {}) => {
    const cy = real({ ...options, container: undefined, headless: true, styleEnabled: true });
    cyInstances.push(cy);
    return cy;
  };
  factory.use = (ext: import('cytoscape').Ext) => real.use(ext);
  return { default: factory };
});
