import { screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { examples } from '../../api/mock';
import { lastCy } from '../../test/cytoscapeHeadless';
import { notificationImpact } from '../../test/fixtures';
import { renderWithProviders } from '../../test/render';
import { DependencyMap } from './DependencyMap';

const IMPACT_CLASSES = ['impact-changed', 'impact-direct', 'impact-indirect', 'impact-potential', 'impact-none'];

function impactClassOf(id: string): string | undefined {
  const el = lastCy().getElementById(id);
  return IMPACT_CLASSES.find((c) => el.hasClass(c));
}

describe('DependencyMap', () => {
  it('mock grafı çizer: döngüdeki iki servis birbirine bağlı', () => {
    renderWithProviders(<DependencyMap graph={examples.graph} />);

    expect(screen.getByRole('img', { name: /8 servis, 12 bağımlılık/ })).toBeInTheDocument();
    const cy = lastCy();
    expect(cy.nodes()).toHaveLength(8);
    expect(cy.edges()).toHaveLength(12);
    const account = cy.getElementById('account');
    expect(account.edgesWith(cy.getElementById('customer'))).toHaveLength(2);
  });

  it('düğüme tıklama olayını servis id ile dışarı verir', () => {
    const onNodeSelect = vi.fn();
    renderWithProviders(<DependencyMap graph={examples.graph} onNodeSelect={onNodeSelect} />);

    lastCy().getElementById('transfer').emit('tap');
    expect(onNodeSelect).toHaveBeenCalledWith('transfer');
  });

  it('boş alana tıklama seçimi temizleme olayını verir, düğüme tıklama vermez', () => {
    const onBackgroundSelect = vi.fn();
    renderWithProviders(<DependencyMap graph={examples.graph} onBackgroundSelect={onBackgroundSelect} />);

    lastCy().getElementById('transfer').emit('tap');
    expect(onBackgroundSelect).not.toHaveBeenCalled();
    lastCy().emit('tap');
    expect(onBackgroundSelect).toHaveBeenCalledTimes(1);
  });

  it('bileşen kaldırılınca Cytoscape örneği yok edilir', () => {
    const { unmount } = renderWithProviders(<DependencyMap graph={examples.graph} />);
    const cy = lastCy();
    unmount();
    expect(cy.destroyed()).toBe(true);
  });

  describe('iki mod', () => {
    it('seçim yokken risk modu: hiçbir elemanda etki sınıfı yok', () => {
      renderWithProviders(<DependencyMap graph={examples.graph} />);
      expect(lastCy().elements(IMPACT_CLASSES.map((c) => `.${c}`).join(','))).toHaveLength(0);
    });

    it('account etkisi verilince etki sınıfları uygulanır, harita yeniden kurulmaz', () => {
      const { rerender } = renderWithProviders(<DependencyMap graph={examples.graph} />);
      const cy = lastCy();
      rerender(<DependencyMap graph={examples.graph} impact={examples.impact} />);

      expect(lastCy()).toBe(cy);
      expect(impactClassOf('account')).toBe('impact-changed');
      for (const id of ['channel-api', 'customer', 'transfer']) expect(impactClassOf(id)).toBe('impact-direct');
      for (const id of ['fraud', 'ledger', 'notification']) expect(impactClassOf(id)).toBe('impact-indirect');
      expect(impactClassOf('core-banking')).toBe('impact-none');
      expect(cy.nodes('.impact-direct, .impact-indirect, .impact-potential')).toHaveLength(6);
      expect(cy.getElementById('ledger->transfer').hasClass('impact-path')).toBe(true);
      expect(impactClassOf('ledger->core-banking')).toBe('impact-none');
    });

    it('notification etkisinde etkilenenler potansiyel sınıfında', () => {
      renderWithProviders(<DependencyMap graph={examples.graph} impact={notificationImpact} />);

      for (const id of ['transfer', 'channel-api', 'ledger']) expect(impactClassOf(id)).toBe('impact-potential');
      expect(lastCy().nodes('.impact-direct, .impact-indirect')).toHaveLength(0);
    });

    it('seçim kalkınca risk moduna döner', () => {
      const { rerender } = renderWithProviders(<DependencyMap graph={examples.graph} impact={examples.impact} />);
      rerender(<DependencyMap graph={examples.graph} impact={null} />);

      expect(lastCy().elements(IMPACT_CLASSES.map((c) => `.${c}`).join(','))).toHaveLength(0);
      expect(lastCy().edges('.impact-path')).toHaveLength(0);
    });
  });

  describe('harita alanı', () => {
    const original = window.ResizeObserver;
    afterEach(() => {
      window.ResizeObserver = original;
    });

    it('kapsayıcı boyutu değişince yeniden boyutlanır ve sığdırılır', () => {
      const callbacks: ResizeObserverCallback[] = [];
      window.ResizeObserver = class {
        constructor(cb: ResizeObserverCallback) {
          callbacks.push(cb);
        }
        observe() {}
        unobserve() {}
        disconnect() {}
      } as unknown as typeof ResizeObserver;

      renderWithProviders(<DependencyMap graph={examples.graph} />);
      const cy = lastCy();
      const resize = vi.spyOn(cy, 'resize');
      const fit = vi.spyOn(cy, 'fit');

      expect(callbacks).toHaveLength(1);
      callbacks[0]!([], {} as ResizeObserver);

      expect(resize).toHaveBeenCalled();
      expect(fit).toHaveBeenCalled();
    });
  });
});
